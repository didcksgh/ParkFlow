package com.parkflow.cli;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;

import com.parkflow.api.client.ParkingApiClient;
import com.parkflow.api.dto.FloorSummaryResponse;
import com.parkflow.api.dto.ParkingSessionResponse;
import com.parkflow.api.dto.ParkingSpaceResponse;
import com.parkflow.api.dto.SpaceSummaryResponse;
import com.parkflow.api.dto.UpdateLicensePlateRequest;
import com.parkflow.api.dto.VehicleEntryResponse;
import com.parkflow.api.dto.VehicleExitResponse;
import com.parkflow.api.exception.ParkingApiException;
import com.parkflow.domain.ParkingSpaceState;

import tools.jackson.core.JacksonException;

class ConsoleControllerTest {
    private static final int LOT_ID = 1;
    private static final String PLATE_NUMBER = "123가4567";
    private static final Instant ENTRY_TIME = Instant.parse("2026-11-05T10:00:00Z");
    private static final Instant EXIT_TIME = Instant.parse("2026-11-05T11:35:00Z");
    private static final String ADMIN_KEY = "test-admin-key";
    private static final long SESSION_ID = 130L;
    private static final String NEW_PLATE = "456나7890";
    private static final String ADMIN_MENU = "========== ParkFlow Admin ==========";
    private static final String DELETE_OK = "Parking session deleted successfully.";
    private static final String DELETE_GOAL = "Deletion objective satisfied.";
    private static final String DELETE_UNKNOWN = "Deletion outcome could not be confirmed.";
    private static final String REALLOCATION_OK = "Parking space reallocated successfully.";
    private static final String REALLOCATION_UNKNOWN =
        "The original reallocation outcome could not be confirmed.";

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

    // Existing public menu tests (16 cases).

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
        assertOutputContains(output, "Total Spaces: 45", "Occupied Space: 10",
            "Available Space: 35", "Exiting ParkFlow...");
        verify(apiClient).getSpaceSummary(LOT_ID);
    }

    @Test
    void enterVehicle_displaysCreatedSessionAndAssignedSpace() throws Exception {
        when(apiClient.enterVehicle(eq(LOT_ID), argThat(request ->
            request != null && PLATE_NUMBER.equals(request.plateNumber()))))
            .thenReturn(new VehicleEntryResponse(LOT_ID, 130L, 2, 3));
        String output = runController("2\n" + PLATE_NUMBER + "\n0\n");
        assertOutputContains(output, "Enter Plate Number: ", "Vehicle entered successfully.",
            "Lot ID: 1", "Session ID: 130", "Assigned Parking Space: B2-03", "Exiting ParkFlow...");
        verify(apiClient).enterVehicle(eq(LOT_ID), argThat(request ->
            request != null && PLATE_NUMBER.equals(request.plateNumber())));
    }

    @Test
    void exitVehicle_displaysParkingDurationAndFee() throws Exception {
        when(apiClient.exitVehicle(eq(LOT_ID), argThat(request ->
            request != null && PLATE_NUMBER.equals(request.plateNumber()))))
            .thenReturn(new VehicleExitResponse(95L, 7000L));
        String output = runController("3\n" + PLATE_NUMBER + "\n0\n");
        assertOutputContains(output, "Enter Plate Number: ", "Vehicle exited successfully.",
            "Time: 95 minutes", "Due: 7000 KRW", "Exiting ParkFlow...");
        verify(apiClient).exitVehicle(eq(LOT_ID), argThat(request ->
            request != null && PLATE_NUMBER.equals(request.plateNumber())));
    }

    @Test
    void getParkingSession_displaysActiveSession() throws Exception {
        when(apiClient.getParkingSession(LOT_ID, 130L))
            .thenReturn(new ParkingSessionResponse(130L, PLATE_NUMBER, ENTRY_TIME, null, null, 2, 3));
        String output = runController("4\n130\n0\n");
        assertOutputContains(output, "Session ID: 130", "Plate Number: " + PLATE_NUMBER,
            "Entry Time: " + ENTRY_TIME, "Exit Time: Not exited yet", "Parking Fee: Not calculated yet",
            "Assigned Parking Space: B2-03", "Exiting ParkFlow...");
        verify(apiClient).getParkingSession(LOT_ID, 130L);
    }

    @Test
    void getParkingSession_displaysClosedSession() throws Exception {
        when(apiClient.getParkingSession(LOT_ID, 130L))
            .thenReturn(new ParkingSessionResponse(130L, PLATE_NUMBER, ENTRY_TIME, EXIT_TIME, 7000L, 1, 12));
        String output = runController("4\n130\n0\n");
        assertOutputContains(output, "Exit Time: " + EXIT_TIME, "Parking Fee: 7000 KRW",
            "Assigned Parking Space: B1-12");
        assertFalse(output.contains("Exit Time: Not exited yet"));
        assertFalse(output.contains("Parking Fee: Not calculated yet"));
        verify(apiClient).getParkingSession(LOT_ID, 130L);
    }

    @Test
    void getParkingHistory_displaysSessionsInReturnedOrder() throws Exception {
        when(apiClient.getParkingHistory(LOT_ID, PLATE_NUMBER)).thenReturn(List.of(
            new ParkingSessionResponse(130L, PLATE_NUMBER, ENTRY_TIME, EXIT_TIME, 7000L, 2, 3),
            new ParkingSessionResponse(145L, PLATE_NUMBER, Instant.parse("2026-11-06T14:00:00Z"),
                null, null, 1, 12)));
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

    @Test
    void run_whenInvalidOption_displaysErrorAndContinues() {
        String output = runController("9\n0\n");
        assertOutputContains(output, "Please, select the valid option", "Exiting ParkFlow...");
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
        assertOutputContains(output, "Invalid Session ID. Please Enter a valid number.", "Exiting ParkFlow...");
        verifyNoInteractions(apiClient);
    }

    @Test
    void enterVehicle_whenAlreadyParked_displaysErrorAndContinues() throws Exception {
        when(apiClient.enterVehicle(eq(LOT_ID), argThat(request ->
            request != null && PLATE_NUMBER.equals(request.plateNumber()))))
            .thenThrow(new ParkingApiException(409, "VEHICLE_ALREADY_PARKED", "This vehicle is already parked."));
        String output = runController("2\n" + PLATE_NUMBER + "\n0\n");
        assertOutputContains(output, "Status Code: 409", "Error Code: VEHICLE_ALREADY_PARKED",
            "Message: This vehicle is already parked.", "Exiting ParkFlow...");
        assertFalse(output.contains("Vehicle entered successfully."));
        verify(apiClient).enterVehicle(eq(LOT_ID), argThat(request ->
            request != null && PLATE_NUMBER.equals(request.plateNumber())));
        verifyNoMoreInteractions(apiClient);
    }

    @Test
    void exitVehicle_whenInvalidPlateNumber_displaysErrorAndContinues() throws Exception {
        when(apiClient.exitVehicle(eq(LOT_ID), argThat(request ->
            request != null && "ABC123".equals(request.plateNumber()))))
            .thenThrow(new ParkingApiException(400, "PLATE_NUMBER_INVALID", "Invalid plate number"));
        String output = runController("3\nABC123\n0\n");
        assertOutputContains(output, "Status Code: 400", "Error Code: PLATE_NUMBER_INVALID",
            "Message: Invalid plate number", "Exiting ParkFlow...");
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
        when(apiClient.getSpaceSummary(LOT_ID)).thenReturn(new SpaceSummaryResponse(45, 0, 45));
        String output = runController("2\n" + PLATE_NUMBER + "\n1\n0\n");
        assertOutputContains(output, "Failed to communicate with the server.", "Details: Connection failed",
            "Available Space: 45", "Exiting ParkFlow...");
        assertFalse(output.contains("Vehicle entered successfully."));
        verify(apiClient).enterVehicle(eq(LOT_ID), argThat(request ->
            request != null && PLATE_NUMBER.equals(request.plateNumber())));
        verify(apiClient).getSpaceSummary(LOT_ID);
        verifyNoMoreInteractions(apiClient);
    }

    @Test
    void run_whenRequestInterrupted_restoresInterruptFlagAndStops() throws Exception {
        when(apiClient.getSpaceSummary(LOT_ID)).thenThrow(new InterruptedException("Request interrupted"));
        boolean wasInterrupted = Thread.interrupted();
        try {
            String output = runController("1\n0\n");
            assertTrue(Thread.currentThread().isInterrupted());
            assertOutputContains(output, "Request interrupted.");
            assertFalse(output.contains("Exiting ParkFlow..."));
            verify(apiClient).getSpaceSummary(LOT_ID);
            verifyNoMoreInteractions(apiClient);
        } finally {
            Thread.interrupted();
            if (wasInterrupted) Thread.currentThread().interrupt();
        }
    }

    // V3 fixtures and helpers.

    private String adminInput(String actions) {
        return "6\n" + ADMIN_KEY + "\n" + actions;
    }

    private String runAdminOperation(String actions) {
        return runController(adminInput(actions + "0\n0\n"));
    }

    private ParkingSessionResponse activeSession() {
        return new ParkingSessionResponse(SESSION_ID, PLATE_NUMBER, ENTRY_TIME, null, null, 1, 2);
    }

    private ParkingSessionResponse completedSession() {
        return new ParkingSessionResponse(SESSION_ID, PLATE_NUMBER, ENTRY_TIME, EXIT_TIME, 7000L, 1, 2);
    }

    private ParkingApiException sessionNotFound() {
        return new ParkingApiException(404, "PARKING_SESSION_NOT_FOUND", "Session not found.");
    }

    private ParkingApiException unauthorized() {
        return new ParkingApiException(401, "ADMIN_KEY_INVALID", "Invalid admin key.");
    }

    private IOException networkFailure() {
        return new IOException("Connection failed");
    }

    private void stubFloorSummaries() throws Exception {
        when(apiClient.getSpaceSummary(LOT_ID)).thenReturn(new SpaceSummaryResponse(5, 2, 3));
        when(apiClient.getFloorSummaries(LOT_ID, ADMIN_KEY)).thenReturn(List.of(
            new FloorSummaryResponse(1, new SpaceSummaryResponse(2, 1, 1)),
            new FloorSummaryResponse(4, new SpaceSummaryResponse(3, 1, 2))));
    }

    private void assertReturnedFromAdmin(String output) {
        assertOutputContains(output, "Admin session ended.", "Exiting ParkFlow...");
        assertFalse(output.contains("Input closed. Exiting ParkFlow..."));
    }

    // Ordinary GET: no automatic retry. Manual retry is allowed.

    @ParameterizedTest
    @ValueSource(strings = {"summary", "session", "history"})
    void publicGet_whenCommunicationFails_returnsToMainWithoutRetry(String operation) throws Exception {
        String input = switch (operation) {
            case "summary" -> {
                when(apiClient.getSpaceSummary(LOT_ID)).thenThrow(networkFailure());
                yield "1\n0\n";
            }
            case "session" -> {
                when(apiClient.getParkingSession(LOT_ID, SESSION_ID)).thenThrow(networkFailure());
                yield "4\n130\n0\n";
            }
            case "history" -> {
                when(apiClient.getParkingHistory(LOT_ID, PLATE_NUMBER)).thenThrow(networkFailure());
                yield "5\n" + PLATE_NUMBER + "\n0\n";
            }
            default -> throw new AssertionError(operation);
        };
        String output = runController(input);
        assertOutputContains(output, "Failed to communicate with the server.", "Exiting ParkFlow...");
        assertFalse(output.contains("Input closed. Exiting ParkFlow..."));
        switch (operation) {
            case "summary" -> verify(apiClient).getSpaceSummary(LOT_ID);
            case "session" -> verify(apiClient).getParkingSession(LOT_ID, SESSION_ID);
            case "history" -> verify(apiClient).getParkingHistory(LOT_ID, PLATE_NUMBER);
            default -> throw new AssertionError(operation);
        }
        verifyNoMoreInteractions(apiClient);
    }

    @Test
    void publicGet_whenUserRetries_manuallySendsSecondRequest() throws Exception {
        when(apiClient.getSpaceSummary(LOT_ID)).thenThrow(networkFailure())
            .thenReturn(new SpaceSummaryResponse(5, 2, 3));
        String output = runController("1\n1\n0\n");
        assertOutputContains(output, "Failed to communicate with the server.", "Available Space: 3",
            "Exiting ParkFlow...");
        verify(apiClient, times(2)).getSpaceSummary(LOT_ID);
        verifyNoMoreInteractions(apiClient);
    }

    @Test
    void exitVehicle_whenCommunicationFails_doesNotRetry() throws Exception {
        when(apiClient.exitVehicle(eq(LOT_ID), argThat(r ->
            r != null && PLATE_NUMBER.equals(r.plateNumber())))).thenThrow(networkFailure());
        String output = runController("3\n" + PLATE_NUMBER + "\n0\n");
        assertOutputContains(output, "Failed to communicate with the server.", "Exiting ParkFlow...");
        assertFalse(output.contains("Vehicle exited successfully."));
        verify(apiClient).exitVehicle(eq(LOT_ID), argThat(r ->
            r != null && PLATE_NUMBER.equals(r.plateNumber())));
        verifyNoMoreInteractions(apiClient);
    }

    // Admin authentication and menu lifecycle.

    @Test
    void admin_whenKeyAccepted_displaysMenuAndLogsOut() throws Exception {
        String output = runAdminOperation("");
        assertOutputContains(output, "Admin authentication successful.", ADMIN_MENU,
            "1. View Detailed Parking Availability", "2. Update License Plate",
            "3. Reallocate Parking Space", "4. Delete Parking Session", "0. Return to Main Menu");
        assertReturnedFromAdmin(output);
        assertFalse(output.contains(ADMIN_KEY));
        verify(apiClient).verifyAdminKey(ADMIN_KEY);
        verifyNoMoreInteractions(apiClient);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void admin_whenKeyBlank_rejectsWithoutCallingApi(String key) {
        String output = runController("6\n" + key + "\n0\n");
        assertOutputContains(output, "Admin key must not be blank.", "Exiting ParkFlow...");
        assertFalse(output.contains(ADMIN_MENU));
        verifyNoInteractions(apiClient);
    }

    @Test
    void admin_whenKeyRejected_doesNotEnterAdminMenu() throws Exception {
        doThrow(unauthorized()).when(apiClient).verifyAdminKey("invalid-key");
        String output = runController("6\ninvalid-key\n0\n");
        assertOutputContains(output, "Status Code: 401", "Error Code: ADMIN_KEY_INVALID", "Exiting ParkFlow...");
        assertFalse(output.contains(ADMIN_MENU));
        assertFalse(output.contains("Admin authentication successful."));
        verify(apiClient).verifyAdminKey("invalid-key");
        verifyNoMoreInteractions(apiClient);
    }

    @Test
    void admin_whenVerificationHasNetworkFailure_returnsToMainWithoutRetry() throws Exception {
        doThrow(networkFailure()).when(apiClient).verifyAdminKey(ADMIN_KEY);
        String output = runController(adminInput("0\n"));
        assertOutputContains(output, "Failed to communicate with the server.", "Exiting ParkFlow...");
        assertFalse(output.contains(ADMIN_MENU));
        verify(apiClient).verifyAdminKey(ADMIN_KEY);
        verifyNoMoreInteractions(apiClient);
    }

    @Test
    void admin_whenKeyHasInvalidHeaderFormat_returnsToMain() throws Exception {
        doThrow(new IllegalArgumentException("Invalid header value"))
            .when(apiClient).verifyAdminKey(ADMIN_KEY);
        String output = runController(adminInput("0\n"));
        assertOutputContains(output, "Invalid admin key or request format.", "Exiting ParkFlow...");
        assertFalse(output.contains(ADMIN_MENU));
        verify(apiClient).verifyAdminKey(ADMIN_KEY);
        verifyNoMoreInteractions(apiClient);
    }

    @Test
    void admin_whenReentered_requiresNewKeyAndUsesItForProtectedRequest() throws Exception {
        String secondKey = "second-test-key";
        when(apiClient.getSpaceSummary(LOT_ID)).thenReturn(new SpaceSummaryResponse(0, 0, 0));
        when(apiClient.getFloorSummaries(LOT_ID, secondKey)).thenReturn(List.of());
        String output = runController(adminInput("0\n6\n" + secondKey + "\n1\n0\n0\n0\n"));
        assertOutputContains(output, "No parking floors found.", "Exiting ParkFlow...");
        InOrder order = inOrder(apiClient);
        order.verify(apiClient).verifyAdminKey(ADMIN_KEY);
        order.verify(apiClient).verifyAdminKey(secondKey);
        order.verify(apiClient).getSpaceSummary(LOT_ID);
        order.verify(apiClient).getFloorSummaries(LOT_ID, secondKey);
        verifyNoMoreInteractions(apiClient);
        assertFalse(output.contains(secondKey));
    }

    @Test
    void admin_whenInputClosedDuringKeyEntry_exitsWithoutCallingApi() {
        String output = runController("6\n");
        assertOutputContains(output, "Input closed. Exiting ParkFlow...");
        verifyNoInteractions(apiClient);
    }

    @Test
    void admin_whenInputClosedAfterAuthentication_exitsGracefully() throws Exception {
        String output = runController(adminInput(""));
        assertOutputContains(output, ADMIN_MENU, "Input closed. Exiting ParkFlow...");
        verify(apiClient).verifyAdminKey(ADMIN_KEY);
        verifyNoMoreInteractions(apiClient);
    }

    @Test
    void admin_whenInvalidOption_keepsAdminMenu() throws Exception {
        String output = runAdminOperation("9\n");
        assertOutputContains(output, "Please, select the valid option");
        assertReturnedFromAdmin(output);
        verify(apiClient).verifyAdminKey(ADMIN_KEY);
        verifyNoMoreInteractions(apiClient);
    }

    // Detailed availability. Floors are selected by actual floor number, not position.

    @Test
    void detailedAvailability_displaysSortedSpacesAndRefreshesOnlyOnRequest() throws Exception {
        stubFloorSummaries();
        when(apiClient.getFloorSpaces(LOT_ID, 4, ADMIN_KEY)).thenReturn(List.of(
            new ParkingSpaceResponse(42, 4, 2, ParkingSpaceState.OCCUPIED),
            new ParkingSpaceResponse(41, 4, 1, ParkingSpaceState.AVAILABLE),
            new ParkingSpaceResponse(43, 4, 3, ParkingSpaceState.AVAILABLE)))
            .thenReturn(List.of(
                new ParkingSpaceResponse(41, 4, 1, ParkingSpaceState.OCCUPIED),
                new ParkingSpaceResponse(42, 4, 2, ParkingSpaceState.OCCUPIED),
                new ParkingSpaceResponse(43, 4, 3, ParkingSpaceState.AVAILABLE)));
        String output = runAdminOperation("1\n4\n9\n1\n0\n0\n");
        assertOutputContains(output, "Floor Availability", "B4 Parking Spaces", "B4-01", "B4-02",
            "B4-03", "[O] AVAILABLE", "[X] OCCUPIED", "Occupied Spaces: 1", "Available Spaces: 2",
            "Occupied Spaces: 2", "Available Spaces: 1", "Please, select the valid option");
        assertTrue(output.indexOf("B4-01") < output.indexOf("B4-02"));
        assertReturnedFromAdmin(output);
        InOrder order = inOrder(apiClient);
        order.verify(apiClient).verifyAdminKey(ADMIN_KEY);
        order.verify(apiClient).getSpaceSummary(LOT_ID);
        order.verify(apiClient).getFloorSummaries(LOT_ID, ADMIN_KEY);
        order.verify(apiClient, times(2)).getFloorSpaces(LOT_ID, 4, ADMIN_KEY);
        order.verify(apiClient).getSpaceSummary(LOT_ID);
        order.verify(apiClient).getFloorSummaries(LOT_ID, ADMIN_KEY);
        verifyNoMoreInteractions(apiClient);
    }

    @Test
    void detailedAvailability_whenInvalidFloorInput_doesNotRequestUnlistedFloor() throws Exception {
        stubFloorSummaries();
        String output = runAdminOperation("1\nabc\n2\n0\n");
        assertOutputContains(output, "Invalid floor number.", "Please select a listed floor.");
        assertReturnedFromAdmin(output);
        verify(apiClient).verifyAdminKey(ADMIN_KEY);
        verify(apiClient, times(3)).getSpaceSummary(LOT_ID);
        verify(apiClient, times(3)).getFloorSummaries(LOT_ID, ADMIN_KEY);
        verifyNoMoreInteractions(apiClient);
    }

    @Test
    void detailedAvailability_whenFloorEmpty_displaysZeroCounts() throws Exception {
        stubFloorSummaries();
        when(apiClient.getFloorSpaces(LOT_ID, 4, ADMIN_KEY)).thenReturn(List.of());
        String output = runAdminOperation("1\n4\n0\n0\n");
        assertOutputContains(output, "No parking spaces found.", "Total Spaces: 0",
            "Occupied Spaces: 0", "Available Spaces: 0");
        assertReturnedFromAdmin(output);
        verify(apiClient).verifyAdminKey(ADMIN_KEY);
        verify(apiClient, times(2)).getSpaceSummary(LOT_ID);
        verify(apiClient, times(2)).getFloorSummaries(LOT_ID, ADMIN_KEY);
        verify(apiClient).getFloorSpaces(LOT_ID, 4, ADMIN_KEY);
        verifyNoMoreInteractions(apiClient);
    }

    @Test
    void detailedAvailability_whenFloorSummaryNetworkFails_returnsToAdminWithoutRetry() throws Exception {
        when(apiClient.getSpaceSummary(LOT_ID)).thenReturn(new SpaceSummaryResponse(5, 2, 3));
        when(apiClient.getFloorSummaries(LOT_ID, ADMIN_KEY)).thenThrow(networkFailure());
        String output = runAdminOperation("1\n");
        assertOutputContains(output, "Failed to communicate with the server.", "Check the current state before retrying.");
        assertReturnedFromAdmin(output);
        verify(apiClient).verifyAdminKey(ADMIN_KEY);
        verify(apiClient).getSpaceSummary(LOT_ID);
        verify(apiClient).getFloorSummaries(LOT_ID, ADMIN_KEY);
        verifyNoMoreInteractions(apiClient);
    }

    @Test
    void detailedAvailability_whenFloorSpacesNetworkFails_returnsToAdminWithoutRetry() throws Exception {
        stubFloorSummaries();
        when(apiClient.getFloorSpaces(LOT_ID, 4, ADMIN_KEY)).thenThrow(networkFailure());
        String output = runAdminOperation("1\n4\n");
        assertOutputContains(output, "Failed to communicate with the server.");
        assertReturnedFromAdmin(output);
        verify(apiClient).verifyAdminKey(ADMIN_KEY);
        verify(apiClient).getSpaceSummary(LOT_ID);
        verify(apiClient).getFloorSummaries(LOT_ID, ADMIN_KEY);
        verify(apiClient).getFloorSpaces(LOT_ID, 4, ADMIN_KEY);
        verifyNoMoreInteractions(apiClient);
    }

    @Test
    void detailedAvailability_whenUnauthorized_endsAdminSession() throws Exception {
        when(apiClient.getSpaceSummary(LOT_ID)).thenReturn(new SpaceSummaryResponse(5, 2, 3));
        when(apiClient.getFloorSummaries(LOT_ID, ADMIN_KEY)).thenThrow(unauthorized());
        String output = runController(adminInput("1\n0\n"));
        assertOutputContains(output, "Error Code: ADMIN_KEY_INVALID", "Admin authentication failed.");
        assertReturnedFromAdmin(output);
        verify(apiClient).verifyAdminKey(ADMIN_KEY);
        verify(apiClient).getSpaceSummary(LOT_ID);
        verify(apiClient).getFloorSummaries(LOT_ID, ADMIN_KEY);
        verifyNoMoreInteractions(apiClient);
    }

    // Admin writes: validate user input, use server result, and never blindly retry.

    @ParameterizedTest
    @ValueSource(strings = {"abc", "0", "-1", "9223372036854775808"})
    void adminMutation_whenInvalidSessionId_doesNotCallMutation(String invalidId) throws Exception {
        String output = runAdminOperation("2\n" + invalidId + "\n3\n" + invalidId + "\n4\n" + invalidId + "\n");
        assertOutputContains(output, "Invalid Session ID. Please Enter a valid number.");
        assertReturnedFromAdmin(output);
        verify(apiClient).verifyAdminKey(ADMIN_KEY);
        verifyNoMoreInteractions(apiClient);
    }

    @Test
    void updateLicensePlate_displaysServerResponse() throws Exception {
        UpdateLicensePlateRequest request = new UpdateLicensePlateRequest(NEW_PLATE);
        when(apiClient.updatePlateNumber(LOT_ID, SESSION_ID, request, ADMIN_KEY))
            .thenReturn(new ParkingSessionResponse(SESSION_ID, NEW_PLATE, ENTRY_TIME, null, null, 1, 2));
        String output = runAdminOperation("2\n130\n" + NEW_PLATE + "\n");
        assertOutputContains(output, "License plate updated successfully.", "Plate Number: " + NEW_PLATE,
            "Assigned Parking Space: B1-02");
        assertReturnedFromAdmin(output);
        InOrder order = inOrder(apiClient);
        order.verify(apiClient).verifyAdminKey(ADMIN_KEY);
        order.verify(apiClient).updatePlateNumber(LOT_ID, SESSION_ID, request, ADMIN_KEY);
        verifyNoMoreInteractions(apiClient);
    }

    @Test
    void updateLicensePlate_whenServerRejectsInput_keepsAdminMenu() throws Exception {
        UpdateLicensePlateRequest request = new UpdateLicensePlateRequest("ABC123");
        when(apiClient.updatePlateNumber(LOT_ID, SESSION_ID, request, ADMIN_KEY))
            .thenThrow(new ParkingApiException(400, "PLATE_NUMBER_INVALID", "Invalid plate number"));
        String output = runAdminOperation("2\n130\nABC123\n");
        assertOutputContains(output, "Status Code: 400", "Error Code: PLATE_NUMBER_INVALID");
        assertFalse(output.contains("License plate updated successfully."));
        assertReturnedFromAdmin(output);
        verify(apiClient).verifyAdminKey(ADMIN_KEY);
        verify(apiClient).updatePlateNumber(LOT_ID, SESSION_ID, request, ADMIN_KEY);
        verifyNoMoreInteractions(apiClient);
    }

    @Test
    void updateLicensePlate_whenCommunicationFails_doesNotRetry() throws Exception {
        UpdateLicensePlateRequest request = new UpdateLicensePlateRequest(NEW_PLATE);
        when(apiClient.updatePlateNumber(LOT_ID, SESSION_ID, request, ADMIN_KEY)).thenThrow(networkFailure());
        String output = runAdminOperation("2\n130\n" + NEW_PLATE + "\n");
        assertOutputContains(output, "Failed to communicate with the server.");
        assertFalse(output.contains("License plate updated successfully."));
        assertReturnedFromAdmin(output);
        verify(apiClient).verifyAdminKey(ADMIN_KEY);
        verify(apiClient).updatePlateNumber(LOT_ID, SESSION_ID, request, ADMIN_KEY);
        verifyNoMoreInteractions(apiClient);
    }

    @Test
    void reallocation_whenSuccessful_displaysNewSpace() throws Exception {
        when(apiClient.reassignParkingSpace(LOT_ID, SESSION_ID, ADMIN_KEY))
            .thenReturn(new ParkingSpaceResponse(12, 1, 2, ParkingSpaceState.OCCUPIED));
        String output = runAdminOperation("3\n130\n");
        assertOutputContains(output, REALLOCATION_OK, "New Assigned Parking Space: B1-02");
        assertReturnedFromAdmin(output);
        verify(apiClient).verifyAdminKey(ADMIN_KEY);
        verify(apiClient).reassignParkingSpace(LOT_ID, SESSION_ID, ADMIN_KEY);
        verifyNoMoreInteractions(apiClient);
    }

    @Test
    void reallocation_whenHttpError_doesNotRunRecovery() throws Exception {
        when(apiClient.reassignParkingSpace(LOT_ID, SESSION_ID, ADMIN_KEY))
            .thenThrow(new ParkingApiException(503, "PARKING_LOT_BUSY", "Lot busy."));
        String output = runAdminOperation("3\n130\n");
        assertOutputContains(output, "Status Code: 503", "Error Code: PARKING_LOT_BUSY");
        assertFalse(output.contains(REALLOCATION_OK));
        assertReturnedFromAdmin(output);
        verify(apiClient).verifyAdminKey(ADMIN_KEY);
        verify(apiClient).reassignParkingSpace(LOT_ID, SESSION_ID, ADMIN_KEY);
        verifyNoMoreInteractions(apiClient);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void reallocation_whenResponseLost_readsCurrentSessionWithoutRetry(boolean active) throws Exception {
        when(apiClient.reassignParkingSpace(LOT_ID, SESSION_ID, ADMIN_KEY)).thenThrow(networkFailure());
        when(apiClient.getParkingSession(LOT_ID, SESSION_ID))
            .thenReturn(active ? activeSession() : completedSession());
        String output = runAdminOperation("3\n130\n");
        assertOutputContains(output, "Reallocation outcome is unknown.", "Current session state:",
            "Assigned Parking Space: B1-02", "Session Status: " + (active ? "ACTIVE" : "COMPLETED"),
            REALLOCATION_UNKNOWN, "No automatic reallocation retry was performed.");
        assertFalse(output.contains(REALLOCATION_OK));
        assertReturnedFromAdmin(output);
        verifyReallocationRecovery();
    }

    @ParameterizedTest
    @ValueSource(strings = {"not-found", "network", "other-http", "json"})
    void reallocation_whenRecoveryGetFails_doesNotSendAdditionalRequest(String failure) throws Exception {
        when(apiClient.reassignParkingSpace(LOT_ID, SESSION_ID, ADMIN_KEY)).thenThrow(networkFailure());
        switch (failure) {
            case "not-found" -> when(apiClient.getParkingSession(LOT_ID, SESSION_ID)).thenThrow(sessionNotFound());
            case "network" -> when(apiClient.getParkingSession(LOT_ID, SESSION_ID)).thenThrow(networkFailure());
            case "other-http" -> when(apiClient.getParkingSession(LOT_ID, SESSION_ID))
                .thenThrow(new ParkingApiException(500, "INTERNAL_ERROR", "Server error."));
            case "json" -> {
                JacksonException error = mock(JacksonException.class);
                when(apiClient.getParkingSession(LOT_ID, SESSION_ID)).thenThrow(error);
            }
            default -> throw new AssertionError(failure);
        }
        String output = runAdminOperation("3\n130\n");
        assertOutputContains(output, REALLOCATION_UNKNOWN, "No automatic reallocation retry was performed.");
        if (failure.equals("not-found")) assertOutputContains(output, "The targeted session was not found.");
        assertFalse(output.contains(REALLOCATION_OK));
        assertReturnedFromAdmin(output);
        verifyReallocationRecovery();
    }

    private void verifyReallocationRecovery() throws Exception {
        InOrder order = inOrder(apiClient);
        order.verify(apiClient).verifyAdminKey(ADMIN_KEY);
        order.verify(apiClient).reassignParkingSpace(LOT_ID, SESSION_ID, ADMIN_KEY);
        order.verify(apiClient).getParkingSession(LOT_ID, SESSION_ID);
        verifyNoMoreInteractions(apiClient);
    }

    @Test
    void reallocation_whenSuccessResponseJsonInvalid_doesNotRetryOrRecover() throws Exception {
        JacksonException error = mock(JacksonException.class);
        when(apiClient.reassignParkingSpace(LOT_ID, SESSION_ID, ADMIN_KEY)).thenThrow(error);
        String output = runAdminOperation("3\n130\n");
        assertOutputContains(output, "Failed to process JSON data.");
        assertFalse(output.contains(REALLOCATION_OK));
        assertReturnedFromAdmin(output);
        verify(apiClient).verifyAdminKey(ADMIN_KEY);
        verify(apiClient).reassignParkingSpace(LOT_ID, SESSION_ID, ADMIN_KEY);
        verifyNoMoreInteractions(apiClient);
    }

    // DELETE recovery: exactly one GET, and at most one conditional DELETE retry.

    @Test
    void deleteSession_whenConfirmed_deletesOnce() throws Exception {
        String output = runAdminOperation("4\n130\nYES\n");
        assertOutputContains(output, DELETE_OK, "Deleted Session ID: 130");
        assertFalse(output.contains(DELETE_GOAL));
        assertReturnedFromAdmin(output);
        verify(apiClient).verifyAdminKey(ADMIN_KEY);
        verify(apiClient).deleteParkingSession(LOT_ID, SESSION_ID, ADMIN_KEY);
        verifyNoMoreInteractions(apiClient);
    }

    @ParameterizedTest
    @ValueSource(strings = {"NO", "", "Y"})
    void deleteSession_whenNotConfirmed_doesNotDelete(String confirmation) throws Exception {
        String output = runAdminOperation("4\n130\n" + confirmation + "\n");
        assertOutputContains(output, "Session deletion cancelled.");
        assertFalse(output.contains(DELETE_OK));
        assertReturnedFromAdmin(output);
        verify(apiClient).verifyAdminKey(ADMIN_KEY);
        verifyNoMoreInteractions(apiClient);
    }

    @Test
    void deleteSession_whenInitialHttp404_doesNotRunRecovery() throws Exception {
        doThrow(sessionNotFound()).when(apiClient).deleteParkingSession(LOT_ID, SESSION_ID, ADMIN_KEY);
        String output = runAdminOperation("4\n130\nYES\n");
        assertOutputContains(output, "Status Code: 404", "Error Code: PARKING_SESSION_NOT_FOUND");
        assertFalse(output.contains(DELETE_OK));
        assertFalse(output.contains(DELETE_GOAL));
        assertReturnedFromAdmin(output);
        verify(apiClient).verifyAdminKey(ADMIN_KEY);
        verify(apiClient).deleteParkingSession(LOT_ID, SESSION_ID, ADMIN_KEY);
        verifyNoMoreInteractions(apiClient);
    }

    @Test
    void deleteSession_whenResponseLostAndGetConfirmsAbsence_doesNotRetry() throws Exception {
        doThrow(networkFailure()).when(apiClient).deleteParkingSession(LOT_ID, SESSION_ID, ADMIN_KEY);
        when(apiClient.getParkingSession(LOT_ID, SESSION_ID)).thenThrow(sessionNotFound());
        String output = runAdminOperation("4\n130\nYES\n");
        assertOutputContains(output, "Deletion outcome is unknown.", DELETE_GOAL, "Session ID: 130");
        assertFalse(output.contains(DELETE_OK));
        assertReturnedFromAdmin(output);
        verifyDeletionRecovery(false);
    }

    @ParameterizedTest
    @ValueSource(strings = {"lot-not-found", "unknown-404", "network", "http-500", "json", "null"})
    void deleteSession_whenRecoveryGetCannotConfirmExistence_doesNotRetry(String failure) throws Exception {
        doThrow(networkFailure()).when(apiClient).deleteParkingSession(LOT_ID, SESSION_ID, ADMIN_KEY);
        switch (failure) {
            case "lot-not-found" -> when(apiClient.getParkingSession(LOT_ID, SESSION_ID))
                .thenThrow(new ParkingApiException(404, "PARKING_LOT_NOT_FOUND", "Lot not found."));
            case "unknown-404" -> when(apiClient.getParkingSession(LOT_ID, SESSION_ID))
                .thenThrow(new ParkingApiException(404, "UNEXPECTED_HTTP_RESPONSE", "Unexpected response."));
            case "network" -> when(apiClient.getParkingSession(LOT_ID, SESSION_ID)).thenThrow(networkFailure());
            case "http-500" -> when(apiClient.getParkingSession(LOT_ID, SESSION_ID))
                .thenThrow(new ParkingApiException(500, "INTERNAL_ERROR", "Server error."));
            case "json" -> {
                JacksonException error = mock(JacksonException.class);
                when(apiClient.getParkingSession(LOT_ID, SESSION_ID)).thenThrow(error);
            }
            case "null" -> when(apiClient.getParkingSession(LOT_ID, SESSION_ID)).thenReturn(null);
            default -> throw new AssertionError(failure);
        }
        String output = runAdminOperation("4\n130\nYES\n");
        assertOutputContains(output, DELETE_UNKNOWN);
        assertFalse(output.contains(DELETE_GOAL));
        assertFalse(output.contains(DELETE_OK));
        assertReturnedFromAdmin(output);
        verifyDeletionRecovery(false);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void deleteSession_whenRecoveryFindsExistingSession_retriesExactlyOnce(boolean active) throws Exception {
        doThrow(networkFailure()).doNothing().when(apiClient).deleteParkingSession(LOT_ID, SESSION_ID, ADMIN_KEY);
        when(apiClient.getParkingSession(LOT_ID, SESSION_ID)).thenReturn(active ? activeSession() : completedSession());
        String output = runAdminOperation("4\n130\nYES\n");
        assertOutputContains(output, "Retrying deletion once...", DELETE_GOAL);
        assertFalse(output.contains(DELETE_OK));
        assertReturnedFromAdmin(output);
        verifyDeletionRecovery(true);
    }

    @Test
    void deleteSession_whenRetryReturnsSessionNotFound_reportsObjectiveSatisfied() throws Exception {
        doThrow(networkFailure()).doThrow(sessionNotFound())
            .when(apiClient).deleteParkingSession(LOT_ID, SESSION_ID, ADMIN_KEY);
        when(apiClient.getParkingSession(LOT_ID, SESSION_ID)).thenReturn(activeSession());
        String output = runAdminOperation("4\n130\nYES\n");
        assertOutputContains(output, DELETE_GOAL);
        assertFalse(output.contains(DELETE_OK));
        assertReturnedFromAdmin(output);
        verifyDeletionRecovery(true);
    }

    @Test
    void deleteSession_whenRetryAlsoLosesResponse_stopsWithoutFurtherGetOrDelete() throws Exception {
        doThrow(networkFailure()).when(apiClient).deleteParkingSession(LOT_ID, SESSION_ID, ADMIN_KEY);
        when(apiClient.getParkingSession(LOT_ID, SESSION_ID)).thenReturn(activeSession());
        String output = runAdminOperation("4\n130\nYES\n");
        assertOutputContains(output, DELETE_UNKNOWN, "No further retry will be performed.");
        assertFalse(output.contains(DELETE_GOAL));
        assertReturnedFromAdmin(output);
        verifyDeletionRecovery(true);
    }

    @ParameterizedTest
    @ValueSource(strings = {"lot-not-found", "unknown-404", "busy"})
    void deleteSession_whenRetryReturnsOtherHttpError_doesNotReportSuccess(String failure) throws Exception {
        ParkingApiException error = switch (failure) {
            case "lot-not-found" -> new ParkingApiException(404, "PARKING_LOT_NOT_FOUND", "Lot not found.");
            case "unknown-404" -> new ParkingApiException(404, "UNEXPECTED_HTTP_RESPONSE", "Unexpected response.");
            case "busy" -> new ParkingApiException(503, "PARKING_LOT_BUSY", "Lot busy.");
            default -> throw new AssertionError(failure);
        };
        doThrow(networkFailure()).doThrow(error).when(apiClient).deleteParkingSession(LOT_ID, SESSION_ID, ADMIN_KEY);
        when(apiClient.getParkingSession(LOT_ID, SESSION_ID)).thenReturn(activeSession());
        String output = runAdminOperation("4\n130\nYES\n");
        assertOutputContains(output, "Status Code: " + error.getStatusCode(), "Error Code: " + error.getErrorCode());
        assertFalse(output.contains(DELETE_GOAL));
        assertFalse(output.contains(DELETE_OK));
        assertReturnedFromAdmin(output);
        verifyDeletionRecovery(true);
    }

    @Test
    void deleteSession_whenRetryUnauthorized_endsAdminSession() throws Exception {
        doThrow(networkFailure()).doThrow(unauthorized())
            .when(apiClient).deleteParkingSession(LOT_ID, SESSION_ID, ADMIN_KEY);
        when(apiClient.getParkingSession(LOT_ID, SESSION_ID)).thenReturn(activeSession());
        String output = runController(adminInput("4\n130\nYES\n0\n"));
        assertOutputContains(output, "Status Code: 401", "Admin authentication failed.");
        assertFalse(output.contains(DELETE_GOAL));
        assertReturnedFromAdmin(output);
        verifyDeletionRecovery(true);
    }

    private void verifyDeletionRecovery(boolean retried) throws Exception {
        InOrder order = inOrder(apiClient);
        order.verify(apiClient).verifyAdminKey(ADMIN_KEY);
        order.verify(apiClient).deleteParkingSession(LOT_ID, SESSION_ID, ADMIN_KEY);
        order.verify(apiClient).getParkingSession(LOT_ID, SESSION_ID);
        if (retried) order.verify(apiClient).deleteParkingSession(LOT_ID, SESSION_ID, ADMIN_KEY);
        verifyNoMoreInteractions(apiClient);
    }

    // Interrupted operations: no replay and no continued menu processing.

    @ParameterizedTest
    @ValueSource(strings = {"reallocate", "delete", "delete-recovery"})
    void adminMutation_whenInterrupted_stopsWithoutRetry(String operation) throws Exception {
        String actions;
        switch (operation) {
            case "reallocate" -> {
                when(apiClient.reassignParkingSpace(LOT_ID, SESSION_ID, ADMIN_KEY))
                    .thenThrow(new InterruptedException("Interrupted"));
                actions = "3\n130\n";
            }
            case "delete" -> {
                doThrow(new InterruptedException("Interrupted"))
                    .when(apiClient).deleteParkingSession(LOT_ID, SESSION_ID, ADMIN_KEY);
                actions = "4\n130\nYES\n";
            }
            case "delete-recovery" -> {
                doThrow(networkFailure()).when(apiClient).deleteParkingSession(LOT_ID, SESSION_ID, ADMIN_KEY);
                when(apiClient.getParkingSession(LOT_ID, SESSION_ID)).thenThrow(new InterruptedException("Interrupted"));
                actions = "4\n130\nYES\n";
            }
            default -> throw new AssertionError(operation);
        }
        boolean wasInterrupted = Thread.interrupted();
        try {
            String output = runAdminOperation(actions);
            assertTrue(Thread.currentThread().isInterrupted());
            assertOutputContains(output, "Request interrupted.");
            assertFalse(output.contains("Exiting ParkFlow..."));
            assertFalse(output.contains(DELETE_GOAL));
            assertFalse(output.contains(REALLOCATION_OK));
            verify(apiClient).verifyAdminKey(ADMIN_KEY);
            if (operation.equals("reallocate")) {
                verify(apiClient).reassignParkingSpace(LOT_ID, SESSION_ID, ADMIN_KEY);
            } else {
                verify(apiClient).deleteParkingSession(LOT_ID, SESSION_ID, ADMIN_KEY);
                if (operation.equals("delete-recovery")) verify(apiClient).getParkingSession(LOT_ID, SESSION_ID);
            }
            verifyNoMoreInteractions(apiClient);
        } finally {
            Thread.interrupted();
            if (wasInterrupted) Thread.currentThread().interrupt();
        }
    }
}
