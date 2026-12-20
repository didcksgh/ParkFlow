package com.parkflow.cli;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Scanner;

import org.junit.jupiter.api.Test;

import com.parkflow.api.client.ParkingApiClient;
import com.parkflow.api.dto.ParkingSessionResponse;
import com.parkflow.api.dto.SpaceSummaryResponse;
import com.parkflow.api.dto.VehicleEntryResponse;
import com.parkflow.api.dto.VehicleExitResponse;
import com.parkflow.api.exception.ParkingApiException;

class ConsoleControllerTest {
    private static final int LOT_ID = 1;
    private static final String PLATE_NUMBER = "123가4567";
    private static final Instant ENTRY_TIME = Instant.parse("2026-11-05T10:00:00Z");
    private static final Instant EXIT_TIME = Instant.parse("2026-11-05T11:35:00Z");

    private final ParkingApiClient apiClient = mock(ParkingApiClient.class);

    private String runController(String input) {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();

        try (Scanner scanner = new Scanner(input);
             PrintStream out = new PrintStream(buffer, true, StandardCharsets.UTF_8)) {
            new ConsoleController(apiClient, LOT_ID, scanner, out).run();
        }

        return buffer.toString(StandardCharsets.UTF_8);
    }

    private void assertOutputContains(String output, String... expectedTexts) {
        for (String expected : expectedTexts) {
            assertTrue(output.contains(expected),
                () -> "Missing output: " + expected + "\nActual output:\n" + output);
        }
    }

    // Menu options and successful responses

    @Test
    void run_whenExitSelected_exitsWithoutCallingApi() {
        String output = runController("0\n");

        assertOutputContains(output, "Exiting ParkFlow...");
        verifyNoInteractions(apiClient);
    }

    @Test
    void getSpaceSummary_displaysExpectedCounts() throws Exception {
        when(apiClient.getSpaceSummary(LOT_ID))
            .thenReturn(new SpaceSummaryResponse(45, 10, 35));

        String output = runController("1\n0\n");

        assertOutputContains(output,
            "Total Spaces: 45",
            "Occupied Space: 10",
            "Available Space: 35",
            "Exiting ParkFlow...");
        verify(apiClient).getSpaceSummary(LOT_ID);
    }

    @Test
    void enterVehicle_displaysCreatedSessionAndAssignedSpace() throws Exception {
        when(apiClient.enterVehicle(eq(LOT_ID), argThat(request ->
            request != null && PLATE_NUMBER.equals(request.plateNumber()))))
            .thenReturn(new VehicleEntryResponse(LOT_ID, 130L, 2, 3));

        String output = runController("2\n" + PLATE_NUMBER + "\n0\n");

        assertOutputContains(output,
            "Enter Plate Number: ",
            "Vehicle entered successfully.",
            "Lot ID: 1",
            "Session ID: 130",
            "Assigned Parking Space: B2-03",
            "Exiting ParkFlow...");
        verify(apiClient).enterVehicle(eq(LOT_ID), argThat(request ->
            request != null && PLATE_NUMBER.equals(request.plateNumber())));
    }

    @Test
    void exitVehicle_displaysParkingDurationAndFee() throws Exception {
        when(apiClient.exitVehicle(eq(LOT_ID), argThat(request ->
            request != null && PLATE_NUMBER.equals(request.plateNumber()))))
            .thenReturn(new VehicleExitResponse(95L, 7000L));

        String output = runController("3\n" + PLATE_NUMBER + "\n0\n");

        assertOutputContains(output,
            "Enter Plate Number: ",
            "Vehicle exited successfully.",
            "Time: 95 minutes",
            "Due: 7000 KRW",
            "Exiting ParkFlow...");
        verify(apiClient).exitVehicle(eq(LOT_ID), argThat(request ->
            request != null && PLATE_NUMBER.equals(request.plateNumber())));
    }

    @Test
    void getParkingSession_displaysActiveSession() throws Exception {
        when(apiClient.getParkingSession(LOT_ID, 130L))
            .thenReturn(new ParkingSessionResponse(
                130L, PLATE_NUMBER, ENTRY_TIME, null, null, 2, 3));

        String output = runController("4\n130\n0\n");

        assertOutputContains(output,
            "Session ID: 130",
            "Plate Number: " + PLATE_NUMBER,
            "Entry Time: " + ENTRY_TIME,
            "Exit Time: Not exited yet",
            "Parking Fee: Not calculated yet",
            "Assigned Parking Space: B2-03",
            "Exiting ParkFlow...");
        verify(apiClient).getParkingSession(LOT_ID, 130L);
    }

    @Test
    void getParkingSession_displaysClosedSession() throws Exception {
        when(apiClient.getParkingSession(LOT_ID, 130L))
            .thenReturn(new ParkingSessionResponse(
                130L, PLATE_NUMBER, ENTRY_TIME, EXIT_TIME, 7000L, 1, 12));

        String output = runController("4\n130\n0\n");

        assertOutputContains(output,
            "Exit Time: " + EXIT_TIME,
            "Parking Fee: 7000 KRW",
            "Assigned Parking Space: B1-12");
        assertFalse(output.contains("Exit Time: Not exited yet"));
        assertFalse(output.contains("Parking Fee: Not calculated yet"));
        verify(apiClient).getParkingSession(LOT_ID, 130L);
    }

    @Test
    void getParkingHistory_displaysSessionsInReturnedOrder() throws Exception {
        when(apiClient.getParkingHistory(LOT_ID, PLATE_NUMBER))
            .thenReturn(List.of(
                new ParkingSessionResponse(
                    130L, PLATE_NUMBER, ENTRY_TIME, EXIT_TIME, 7000L, 2, 3),
                new ParkingSessionResponse(
                    145L, PLATE_NUMBER, Instant.parse("2026-11-06T14:00:00Z"),
                    null, null, 1, 12)
            ));

        String output = runController("5\n" + PLATE_NUMBER + "\n0\n");

        String firstSession = "Session ID: 130";
        String secondSession = "Session ID: 145";
        String firstLocation = "Assigned Parking Space: B2-03";
        String secondLocation = "Assigned Parking Space: B1-12";

        assertOutputContains(output, firstSession, secondSession, firstLocation, secondLocation);
        assertTrue(output.indexOf(firstSession) < output.indexOf(firstLocation));
        assertTrue(output.indexOf(firstLocation) < output.indexOf(secondSession));
        assertTrue(output.indexOf(secondSession) < output.indexOf(secondLocation));
        verify(apiClient).getParkingHistory(LOT_ID, PLATE_NUMBER);
    }

    @Test
    void getParkingHistory_whenEmpty_displaysNoHistory() throws Exception {
        when(apiClient.getParkingHistory(LOT_ID, PLATE_NUMBER)).thenReturn(List.of());

        String output = runController("5\n" + PLATE_NUMBER + "\n0\n");

        assertOutputContains(output, "No parking history found.");
        assertFalse(output.contains("Session ID:"));
        verify(apiClient).getParkingHistory(LOT_ID, PLATE_NUMBER);
    }

    // Input handling

    @Test
    void run_whenInvalidOption_displaysErrorAndContinues() {
        String output = runController("9\n0\n");

        assertOutputContains(output,
            "Please, select the valid option",
            "Exiting ParkFlow...");
        verifyNoInteractions(apiClient);
    }

    @Test
    void run_whenInputClosedAtMenu_exitsGracefully() {
        String output = runController("");

        assertOutputContains(output, "Input closed. Exiting ParkFlow...");
        verifyNoInteractions(apiClient);
    }

    @Test
    void enterVehicle_whenInputClosed_exitsGracefully() {
        String output = runController("2\n");

        assertOutputContains(output, "Input closed. Exiting ParkFlow...");
        assertFalse(output.contains("Vehicle entered successfully."));
        verifyNoInteractions(apiClient);
    }

    @Test
    void getParkingSession_whenInvalidSessionId_displaysErrorAndContinues() {
        String output = runController("4\nabc\n0\n");

        assertOutputContains(output,
            "Invalid Session ID. Please Enter a valid number.",
            "Exiting ParkFlow...");
        verifyNoInteractions(apiClient);
    }

    // Error handling and control flow

    @Test
    void enterVehicle_whenAlreadyParked_displaysErrorAndContinues() throws Exception {
        when(apiClient.enterVehicle(eq(LOT_ID), argThat(request ->
            request != null && PLATE_NUMBER.equals(request.plateNumber()))))
            .thenThrow(new ParkingApiException(
                409, "VEHICLE_ALREADY_PARKED", "This vehicle is already parked."));

        String output = runController("2\n" + PLATE_NUMBER + "\n0\n");

        assertOutputContains(output,
            "Status Code: 409",
            "Error Code: VEHICLE_ALREADY_PARKED",
            "Message: This vehicle is already parked.",
            "Exiting ParkFlow...");
        assertFalse(output.contains("Vehicle entered successfully."));
        verify(apiClient).enterVehicle(eq(LOT_ID), argThat(request ->
            request != null && PLATE_NUMBER.equals(request.plateNumber())));
        verifyNoMoreInteractions(apiClient);
    }

    @Test
    void exitVehicle_whenInvalidPlateNumber_displaysErrorAndContinues() throws Exception {
        when(apiClient.exitVehicle(eq(LOT_ID), argThat(request ->
            request != null && "ABC123".equals(request.plateNumber()))))
            .thenThrow(new ParkingApiException(
                400, "PLATE_NUMBER_INVALID", "Invalid plate number"));

        String output = runController("3\nABC123\n0\n");

        assertOutputContains(output,
            "Status Code: 400",
            "Error Code: PLATE_NUMBER_INVALID",
            "Message: Invalid plate number",
            "Exiting ParkFlow...");
        assertFalse(output.contains("Vehicle exited successfully."));
        verify(apiClient).exitVehicle(eq(LOT_ID), argThat(request ->
            request != null && "ABC123".equals(request.plateNumber())));
        verifyNoMoreInteractions(apiClient);
    }

    @Test
    void enterVehicle_whenCommunicationFails_displaysErrorWithoutRetrying() throws Exception {
        when(apiClient.enterVehicle(eq(LOT_ID), argThat(request ->
            request != null && PLATE_NUMBER.equals(request.plateNumber()))))
            .thenThrow(new IOException("Connection failed"));
        when(apiClient.getSpaceSummary(LOT_ID))
            .thenReturn(new SpaceSummaryResponse(45, 0, 45));

        String output = runController("2\n" + PLATE_NUMBER + "\n1\n0\n");

        assertOutputContains(output,
            "Failed to communicate with the server.",
            "Details: Connection failed",
            "Available Space: 45",
            "Exiting ParkFlow...");
        assertFalse(output.contains("Vehicle entered successfully."));
        verify(apiClient).enterVehicle(eq(LOT_ID), argThat(request ->
            request != null && PLATE_NUMBER.equals(request.plateNumber())));
        verify(apiClient).getSpaceSummary(LOT_ID);
        verifyNoMoreInteractions(apiClient);
    }

    @Test
    void run_whenRequestInterrupted_restoresInterruptFlagAndStops() throws Exception {
        when(apiClient.getSpaceSummary(LOT_ID))
            .thenThrow(new InterruptedException("Request interrupted"));

        // Clear and remember any pre-existing interrupt status on the test thread.
        boolean wasInterrupted = Thread.interrupted();
        try {
            String output = runController("1\n0\n");

            assertTrue(Thread.currentThread().isInterrupted());
            assertOutputContains(output, "Request interrupted.");
            assertFalse(output.contains("Exiting ParkFlow..."));
            verify(apiClient).getSpaceSummary(LOT_ID);
            verifyNoMoreInteractions(apiClient);
        } finally {
            // Do not leak the interrupt status into subsequent tests.
            Thread.interrupted();
            if (wasInterrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
