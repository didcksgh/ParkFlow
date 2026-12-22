package com.parkflow.api.controller;

import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.parkflow.config.AdminWebConfig;
import com.parkflow.domain.FloorSummary;
import com.parkflow.domain.ParkingEntryResult;
import com.parkflow.domain.ParkingExitResult;
import com.parkflow.domain.ParkingSessionSnapshot;
import com.parkflow.domain.ParkingSpaceSnapshot;
import com.parkflow.domain.ParkingSpaceState;
import com.parkflow.domain.SpaceSummary;
import com.parkflow.exception.ParkingException;
import com.parkflow.exception.ParkingFailure;
import com.parkflow.service.ParkingService;

@WebMvcTest(
    controllers = {ParkingRestController.class, AdminAuthController.class},
    properties = "parkflow.admin.key=test-admin-key"
)
@Import(AdminWebConfig.class)
class ParkingRestControllerTest {
    private static final String ADMIN_AUTH = "Bearer test-admin-key";
    private static final int LOT_ID = 1;
    private static final int UNKNOWN_LOT_ID = 999;
    private static final long SESSION_ID = 130L;
    private static final String PLATE_NUMBER = "123가4567";
    private static final String LOT_PATH = "/lots/1";
    private static final String SESSIONS_PATH = LOT_PATH + "/parking_sessions";
    private static final String EXIT_PATH = SESSIONS_PATH + "/exit";
    private static final String FLOORS_PATH = LOT_PATH + "/floors";
    private static final String VALID_PLATE_JSON = "{\"plate_number\":\"" + PLATE_NUMBER + "\"}";
    private static final Instant ENTRY_TIME = Instant.parse("2026-11-05T10:00:00Z");
    private static final Instant EXIT_TIME = Instant.parse("2026-11-05T11:35:00Z");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ParkingService service;

    private MockHttpServletRequestBuilder postJson(String path, String body) {
        return post(path)
            .contentType(MediaType.APPLICATION_JSON)
            .content(body);
    }

    // Overall availability

    @Test
    void getSpaceSummary_returnsExpectedResponse() throws Exception {
        when(service.getSpaceSummary(LOT_ID))
            .thenReturn(new SpaceSummary(45, 5, 40));

        mockMvc.perform(get(LOT_PATH + "/space/summary"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.total_space_count").value(45))
            .andExpect(jsonPath("$.occupied_space_count").value(5))
            .andExpect(jsonPath("$.available_space_count").value(40));

        verify(service).getSpaceSummary(LOT_ID);
    }

    @Test
    void getSpaceSummary_whenLotNotFound_returnsNotFound() throws Exception {
        String message = "Parking lot not found: 999";
        when(service.getSpaceSummary(UNKNOWN_LOT_ID))
            .thenThrow(new ParkingException(ParkingFailure.LOT_NOT_FOUND, message));

        mockMvc.perform(get("/lots/999/space/summary"))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.error_code").value("PARKING_LOT_NOT_FOUND"))
            .andExpect(jsonPath("$.msg").value(message));

        verify(service).getSpaceSummary(UNKNOWN_LOT_ID);
    }

    // Entry

    @Test
    void enterVehicle_returnsCreatedSession() throws Exception {
        when(service.enterVehicle(LOT_ID, PLATE_NUMBER))
            .thenReturn(new ParkingEntryResult(SESSION_ID, 2, 3));

        mockMvc.perform(postJson(SESSIONS_PATH, VALID_PLATE_JSON))
            .andExpect(status().isCreated())
            .andExpect(header().string("Location", SESSIONS_PATH + "/" + SESSION_ID))
            .andExpect(jsonPath("$.lot_id").value(LOT_ID))
            .andExpect(jsonPath("$.session_id").value(130))
            .andExpect(jsonPath("$.floor_number").value(2))
            .andExpect(jsonPath("$.space_number").value(3))
            .andExpect(jsonPath("$.space_id").doesNotHaveJsonPath())
            .andExpect(jsonPath("$.current_state").doesNotHaveJsonPath());

        verify(service).enterVehicle(LOT_ID, PLATE_NUMBER);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "{\"plate_number\":\"ABC123\"}",
        "{\"plate_number\":\"\"}",
        "{\"plate_number\":\"   \"}",
        "{\"plate_number\":null}",
        "{}"
    })
    void enterVehicle_whenPlateIsInvalid_returnsBadRequest(String body) throws Exception {
        mockMvc.perform(postJson(SESSIONS_PATH, body))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.error_code").value("PLATE_NUMBER_INVALID"))
            .andExpect(jsonPath("$.msg").value("Invalid plate number"));

        verifyNoInteractions(service);
    }

    @Test
    void enterVehicle_whenAlreadyParked_returnsConflict() throws Exception {
        String message = "Vehicle already parked: " + PLATE_NUMBER;
        when(service.enterVehicle(LOT_ID, PLATE_NUMBER))
            .thenThrow(new ParkingException(ParkingFailure.VEHICLE_ALREADY_PARKED, message));

        mockMvc.perform(postJson(SESSIONS_PATH, VALID_PLATE_JSON))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.error_code").value("VEHICLE_ALREADY_PARKED"))
            .andExpect(jsonPath("$.msg").value(message));

        verify(service).enterVehicle(LOT_ID, PLATE_NUMBER);
    }

    @Test
    void enterVehicle_whenLotIsFull_returnsConflict() throws Exception {
        String message = "Parking lot full.";
        when(service.enterVehicle(LOT_ID, PLATE_NUMBER))
            .thenThrow(new ParkingException(ParkingFailure.LOT_FULL, message));

        mockMvc.perform(postJson(SESSIONS_PATH, VALID_PLATE_JSON))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.error_code").value("PARKING_LOT_FULL"))
            .andExpect(jsonPath("$.msg").value(message));

        verify(service).enterVehicle(LOT_ID, PLATE_NUMBER);
    }

    // Exit

    @Test
    void exitVehicle_returnsDurationAndFee() throws Exception {
        when(service.exitVehicle(LOT_ID, PLATE_NUMBER))
            .thenReturn(new ParkingExitResult(95L, 7000L));

        mockMvc.perform(postJson(EXIT_PATH, VALID_PLATE_JSON))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.parking_duration_min").value(95))
            .andExpect(jsonPath("$.parking_fee_krw").value(7000));

        verify(service).exitVehicle(LOT_ID, PLATE_NUMBER);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "{\"plate_number\":\"ABC123\"}",
        "{\"plate_number\":\"\"}",
        "{\"plate_number\":\"   \"}",
        "{\"plate_number\":null}",
        "{}"
    })
    void exitVehicle_whenPlateIsInvalid_returnsBadRequest(String body) throws Exception {
        mockMvc.perform(postJson(EXIT_PATH, body))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.error_code").value("PLATE_NUMBER_INVALID"))
            .andExpect(jsonPath("$.msg").value("Invalid plate number"));

        verifyNoInteractions(service);
    }

    @Test
    void exitVehicle_whenSessionNotFound_returnsNotFound() throws Exception {
        String message = "Parking session not found for the plate: " + PLATE_NUMBER;
        when(service.exitVehicle(LOT_ID, PLATE_NUMBER))
            .thenThrow(new ParkingException(ParkingFailure.SESSION_NOT_FOUND, message));

        mockMvc.perform(postJson(EXIT_PATH, VALID_PLATE_JSON))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.error_code").value("PARKING_SESSION_NOT_FOUND"))
            .andExpect(jsonPath("$.msg").value(message));

        verify(service).exitVehicle(LOT_ID, PLATE_NUMBER);
    }

    @Test
    void exitVehicle_whenAlreadyExited_returnsConflict() throws Exception {
        String message = "Parking session already exited.";
        when(service.exitVehicle(LOT_ID, PLATE_NUMBER))
            .thenThrow(new ParkingException(ParkingFailure.SESSION_ALREADY_CLOSED, message));

        mockMvc.perform(postJson(EXIT_PATH, VALID_PLATE_JSON))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.error_code").value("PARKING_SESSION_ALREADY_EXITED"))
            .andExpect(jsonPath("$.msg").value(message));

        verify(service).exitVehicle(LOT_ID, PLATE_NUMBER);
    }

    // Session lookup

    @Test
    void getParkingSession_returnsActiveSession() throws Exception {
        when(service.getParkingSession(LOT_ID, SESSION_ID))
            .thenReturn(new ParkingSessionSnapshot(
                SESSION_ID, PLATE_NUMBER, ENTRY_TIME, null, null, 2, 3
            ));

        mockMvc.perform(get(SESSIONS_PATH + "/{sessionId}", SESSION_ID))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.session_id").value(130))
            .andExpect(jsonPath("$.plate_number").value(PLATE_NUMBER))
            .andExpect(jsonPath("$.entry_time").value(ENTRY_TIME.toString()))
            .andExpect(jsonPath("$.exit_time").value(nullValue()))
            .andExpect(jsonPath("$.parking_fee_krw").value(nullValue()))
            .andExpect(jsonPath("$.floor_number").value(2))
            .andExpect(jsonPath("$.space_number").value(3))
            .andExpect(jsonPath("$.space_id").doesNotHaveJsonPath())
            .andExpect(jsonPath("$.current_state").doesNotHaveJsonPath());

        verify(service).getParkingSession(LOT_ID, SESSION_ID);
    }

    @Test
    void getParkingSession_returnsClosedSession() throws Exception {
        when(service.getParkingSession(LOT_ID, SESSION_ID))
            .thenReturn(new ParkingSessionSnapshot(
                SESSION_ID, PLATE_NUMBER, ENTRY_TIME, EXIT_TIME, 7000L, 2, 3
            ));

        mockMvc.perform(get(SESSIONS_PATH + "/{sessionId}", SESSION_ID))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.session_id").value(130))
            .andExpect(jsonPath("$.plate_number").value(PLATE_NUMBER))
            .andExpect(jsonPath("$.entry_time").value(ENTRY_TIME.toString()))
            .andExpect(jsonPath("$.exit_time").value(EXIT_TIME.toString()))
            .andExpect(jsonPath("$.parking_fee_krw").value(7000))
            .andExpect(jsonPath("$.floor_number").value(2))
            .andExpect(jsonPath("$.space_number").value(3));

        verify(service).getParkingSession(LOT_ID, SESSION_ID);
    }

    @Test
    void getParkingSession_whenSessionNotFound_returnsNotFound() throws Exception {
        long unknownSessionId = 999L;
        String message = "Parking session not found: 999";
        when(service.getParkingSession(LOT_ID, unknownSessionId))
            .thenThrow(new ParkingException(ParkingFailure.SESSION_NOT_FOUND, message));

        mockMvc.perform(get(SESSIONS_PATH + "/{sessionId}", unknownSessionId))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.error_code").value("PARKING_SESSION_NOT_FOUND"))
            .andExpect(jsonPath("$.msg").value(message));

        verify(service).getParkingSession(LOT_ID, unknownSessionId);
    }

    // Vehicle history

    @Test
    void getParkingHistory_returnsSessionList() throws Exception {
        List<ParkingSessionSnapshot> history = List.of(
            new ParkingSessionSnapshot(
                101L, PLATE_NUMBER,
                Instant.parse("2026-11-01T09:00:00Z"),
                Instant.parse("2026-11-01T10:00:00Z"),
                3000L, 1, 2
            ),
            new ParkingSessionSnapshot(
                SESSION_ID, PLATE_NUMBER, ENTRY_TIME, null, null, 2, 3
            )
        );
        when(service.getParkingHistory(LOT_ID, PLATE_NUMBER)).thenReturn(history);

        mockMvc.perform(get(SESSIONS_PATH).queryParam("plate_number", PLATE_NUMBER))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(2))
            .andExpect(jsonPath("$[0].session_id").value(101))
            .andExpect(jsonPath("$[0].plate_number").value(PLATE_NUMBER))
            .andExpect(jsonPath("$[0].entry_time").value("2026-11-01T09:00:00Z"))
            .andExpect(jsonPath("$[0].exit_time").value("2026-11-01T10:00:00Z"))
            .andExpect(jsonPath("$[0].parking_fee_krw").value(3000))
            .andExpect(jsonPath("$[0].floor_number").value(1))
            .andExpect(jsonPath("$[0].space_number").value(2))
            .andExpect(jsonPath("$[1].session_id").value(130))
            .andExpect(jsonPath("$[1].plate_number").value(PLATE_NUMBER))
            .andExpect(jsonPath("$[1].entry_time").value(ENTRY_TIME.toString()))
            .andExpect(jsonPath("$[1].exit_time").value(nullValue()))
            .andExpect(jsonPath("$[1].parking_fee_krw").value(nullValue()))
            .andExpect(jsonPath("$[1].floor_number").value(2))
            .andExpect(jsonPath("$[1].space_number").value(3));

        verify(service).getParkingHistory(LOT_ID, PLATE_NUMBER);
    }

    @Test
    void getParkingHistory_whenNoHistory_returnsEmptyArray() throws Exception {
        when(service.getParkingHistory(LOT_ID, PLATE_NUMBER)).thenReturn(List.of());

        mockMvc.perform(get(SESSIONS_PATH).queryParam("plate_number", PLATE_NUMBER))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$").isArray())
            .andExpect(jsonPath("$.length()").value(0));

        verify(service).getParkingHistory(LOT_ID, PLATE_NUMBER);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ABC123", "", "   "})
    void getParkingHistory_whenPlateIsInvalid_returnsBadRequest(String plate) throws Exception {
        mockMvc.perform(get(SESSIONS_PATH).queryParam("plate_number", plate))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.error_code").value("PLATE_NUMBER_INVALID"))
            .andExpect(jsonPath("$.msg").value("Invalid plate number"));

        verifyNoInteractions(service);
    }

    @Test
    void getParkingHistory_whenPlateIsMissing_returnsBadRequest() throws Exception {
        mockMvc.perform(get(SESSIONS_PATH))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.error_code").value("PLATE_NUMBER_INVALID"))
            .andExpect(jsonPath("$.msg").value("Missing required plate_number parameter"));

        verifyNoInteractions(service);
    }

    // Floor summaries (administrator authentication required)

    @Test
    void getFloorSummaries_returnsNestedSummaries() throws Exception {
        when(service.getFloorSummaries(LOT_ID)).thenReturn(List.of(
            new FloorSummary(1, new SpaceSummary(15, 15, 0)),
            new FloorSummary(2, new SpaceSummary(10, 3, 7))
        ));

        mockMvc.perform(get(FLOORS_PATH).header("Authorization", ADMIN_AUTH))
            .andExpect(header().string("Cache-Control", "no-store"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(2))
            .andExpect(jsonPath("$[0].floor_number").value(1))
            .andExpect(jsonPath("$[0].space_summary.total_space_count").value(15))
            .andExpect(jsonPath("$[0].space_summary.occupied_space_count").value(15))
            .andExpect(jsonPath("$[0].space_summary.available_space_count").value(0))
            .andExpect(jsonPath("$[1].floor_number").value(2))
            .andExpect(jsonPath("$[1].space_summary.total_space_count").value(10))
            .andExpect(jsonPath("$[1].space_summary.occupied_space_count").value(3))
            .andExpect(jsonPath("$[1].space_summary.available_space_count").value(7));

        verify(service).getFloorSummaries(LOT_ID);
    }

    @Test
    void getFloorSummaries_whenNoFloors_returnsEmptyArray() throws Exception {
        when(service.getFloorSummaries(LOT_ID)).thenReturn(List.of());

        mockMvc.perform(get(FLOORS_PATH).header("Authorization", ADMIN_AUTH))
            .andExpect(header().string("Cache-Control", "no-store"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$").isArray())
            .andExpect(jsonPath("$.length()").value(0));

        verify(service).getFloorSummaries(LOT_ID);
    }

    @Test
    void getFloorSummaries_whenLotNotFound_returnsNotFound() throws Exception {
        String message = "Parking lot not found: 999";
        when(service.getFloorSummaries(UNKNOWN_LOT_ID))
            .thenThrow(new ParkingException(ParkingFailure.LOT_NOT_FOUND, message));

        mockMvc.perform(get("/lots/999/floors").header("Authorization", ADMIN_AUTH))
            .andExpect(header().string("Cache-Control", "no-store"))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.error_code").value("PARKING_LOT_NOT_FOUND"))
            .andExpect(jsonPath("$.msg").value(message));

        verify(service).getFloorSummaries(UNKNOWN_LOT_ID);
    }

    // Individual space snapshots on a floor

    @Test
    void getFloorSpaces_returnsSpaceSnapshots() throws Exception {
        when(service.getFloorSpaces(LOT_ID, 2)).thenReturn(List.of(
            new ParkingSpaceSnapshot(16, 2, 1, ParkingSpaceState.OCCUPIED),
            new ParkingSpaceSnapshot(17, 2, 2, ParkingSpaceState.AVAILABLE)
        ));

        mockMvc.perform(get(FLOORS_PATH + "/{floorNumber}/spaces", 2).header("Authorization", ADMIN_AUTH))
            .andExpect(header().string("Cache-Control", "no-store"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(2))
            .andExpect(jsonPath("$[0].space_id").value(16))
            .andExpect(jsonPath("$[0].floor_number").value(2))
            .andExpect(jsonPath("$[0].space_number").value(1))
            .andExpect(jsonPath("$[0].current_state").value("OCCUPIED"))
            .andExpect(jsonPath("$[1].space_id").value(17))
            .andExpect(jsonPath("$[1].floor_number").value(2))
            .andExpect(jsonPath("$[1].space_number").value(2))
            .andExpect(jsonPath("$[1].current_state").value("AVAILABLE"));

        verify(service).getFloorSpaces(LOT_ID, 2);
    }

    @Test
    void getFloorSpaces_whenFloorIsEmpty_returnsEmptyArray() throws Exception {
        when(service.getFloorSpaces(LOT_ID, 2)).thenReturn(List.of());

        mockMvc.perform(get(FLOORS_PATH + "/{floorNumber}/spaces", 2).header("Authorization", ADMIN_AUTH))
            .andExpect(header().string("Cache-Control", "no-store"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$").isArray())
            .andExpect(jsonPath("$.length()").value(0));

        verify(service).getFloorSpaces(LOT_ID, 2);
    }

    @Test
    void getFloorSpaces_whenFloorNotFound_returnsNotFound() throws Exception {
        String message = "Parking floor is not found.";
        when(service.getFloorSpaces(LOT_ID, 4))
            .thenThrow(new ParkingException(ParkingFailure.FLOOR_NOT_FOUND, message));

        mockMvc.perform(get(FLOORS_PATH + "/{floorNumber}/spaces", 4).header("Authorization", ADMIN_AUTH))
            .andExpect(header().string("Cache-Control", "no-store"))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.error_code").value("PARKING_FLOOR_NOT_FOUND"))
            .andExpect(jsonPath("$.msg").value(message));

        verify(service).getFloorSpaces(LOT_ID, 4);
    }

    @Test
    void getFloorSpaces_whenLotNotFound_returnsNotFound() throws Exception {
        String message = "Parking lot not found: 999";
        when(service.getFloorSpaces(UNKNOWN_LOT_ID, 2))
            .thenThrow(new ParkingException(ParkingFailure.LOT_NOT_FOUND, message));

        mockMvc.perform(get("/lots/999/floors/2/spaces").header("Authorization", ADMIN_AUTH))
            .andExpect(header().string("Cache-Control", "no-store"))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.error_code").value("PARKING_LOT_NOT_FOUND"))
            .andExpect(jsonPath("$.msg").value(message));

        verify(service).getFloorSpaces(UNKNOWN_LOT_ID, 2);
    }

    // Shared exception handler: do not expose internal state details.

    @Test
    void exitVehicle_whenInternalStateIsInvalid_returnsGenericServerError() throws Exception {
        when(service.exitVehicle(LOT_ID, PLATE_NUMBER))
            .thenThrow(new IllegalStateException("Active session references an available parking space."));

        mockMvc.perform(postJson(EXIT_PATH, VALID_PLATE_JSON))
            .andExpect(status().isInternalServerError())
            .andExpect(jsonPath("$.error_code").value("INTERNAL_SERVER_ERROR"))
            .andExpect(jsonPath("$.msg").value("An unexpected internal server error occurred"));

        verify(service).exitVehicle(LOT_ID, PLATE_NUMBER);
    }

    // Phase 5: administrator authentication

    @Test
    void verifyAdminKey_whenValid_returnsNoContent() throws Exception {
        mockMvc.perform(get("/admin/auth/verify")
                .header("Authorization", ADMIN_AUTH))
            .andExpect(status().isNoContent())
            .andExpect(header().string("Cache-Control", "no-store"));
        verifyNoInteractions(service);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "/admin/auth/verify", "/lots/1/floors", "/lots/1/floors/1/spaces"
    })
    void protectedEndpoint_whenKeyIsMissing_returnsUnauthorized(String path) throws Exception {
        mockMvc.perform(get(path))
            .andExpect(status().isUnauthorized())
            .andExpect(header().string("WWW-Authenticate", "Bearer"))
            .andExpect(header().string("Cache-Control", "no-store"))
            .andExpect(jsonPath("$.error_code").value("ADMIN_KEY_INVALID"));
        verifyNoInteractions(service);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "/admin/auth/verify", "/lots/1/floors", "/lots/1/floors/1/spaces"
    })
    void protectedEndpoint_whenKeyIsInvalid_returnsUnauthorized(String path) throws Exception {
        mockMvc.perform(get(path).header("Authorization", "Bearer wrong-key"))
            .andExpect(status().isUnauthorized())
            .andExpect(header().string("WWW-Authenticate", "Bearer"))
            .andExpect(header().string("Cache-Control", "no-store"))
            .andExpect(jsonPath("$.error_code").value("ADMIN_KEY_INVALID"));
        verifyNoInteractions(service);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Basic test-admin-key", "test-admin-key", "Bearer "})
    void verifyAdminKey_whenMalformed_returnsUnauthorized(String authorization) throws Exception {
        mockMvc.perform(get("/admin/auth/verify").header("Authorization", authorization))
            .andExpect(status().isUnauthorized())
            .andExpect(header().string("WWW-Authenticate", "Bearer"))
            .andExpect(header().string("Cache-Control", "no-store"))
            .andExpect(jsonPath("$.error_code").value("ADMIN_KEY_INVALID"));
        verifyNoInteractions(service);
    }
}
