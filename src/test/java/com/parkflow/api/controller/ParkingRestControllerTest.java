package com.parkflow.api.controller;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.parkflow.domain.ParkingExitResult;
import com.parkflow.domain.ParkingSessionSnapshot;
import com.parkflow.domain.SpaceSummary;
import com.parkflow.exception.ParkingException;
import com.parkflow.exception.ParkingFailure;
import com.parkflow.service.ParkingService;

@WebMvcTest (ParkingRestController.class)
public class ParkingRestControllerTest {
    @Autowired 
    private MockMvc mockMvc;

    @MockitoBean 
    private ParkingService service;

    @Test 
    void getSpaceSummary_returnsExpectedResponse() throws Exception {
        when(service.getSpaceSummary(1))
            .thenReturn(new SpaceSummary(45, 0, 45));

        mockMvc.perform(get("/lots/1/space/summary"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.total_space_count").value(45))
            .andExpect(jsonPath("$.occupied_space_count").value(0))
            .andExpect(jsonPath("$.available_space_count").value(45));

        verify(service).getSpaceSummary(1);
    }   

    @Test 
    void getSpaceSummary_lotNotFound_returnsNotFound() throws Exception {
        when(service.getSpaceSummary(999))
            .thenThrow(new ParkingException(ParkingFailure.LOT_NOT_FOUND, "Parking lot not found: 999"));

        mockMvc.perform(get("/lots/999/space/summary"))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.error_code").value("PARKING_LOT_NOT_FOUND"))
            .andExpect(jsonPath("$.msg").value("Parking lot not found: 999"));

        verify(service).getSpaceSummary(999);
    }

    @Test 
    void enterVehicle_returnsCreatedSession() throws Exception{
        when(service.enterVehicle(1, "123가4567"))
            .thenReturn(130L);

        mockMvc.perform(
            post("/lots/1/parking_sessions")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"plate_number\":\"123가4567\"}")
            )
            .andExpect(status().isCreated())
            .andExpect(header().string("Location", "/lots/1/parking_sessions/130"))
            .andExpect(jsonPath("$.lot_id").value(1))
            .andExpect(jsonPath("$.session_id").value(130));

        verify(service).enterVehicle(1, "123가4567");
    }

    @Test 
    void enterVehicle_invalidPlate_returnsBadRequest() throws Exception {
        mockMvc.perform(
            post("/lots/1/parking_sessions")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"plate_number\":\"ABC123\"}")
        )
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.error_code").value("PLATE_NUMBER_INVALID"))
            .andExpect(jsonPath("$.msg").value("Invalid plate number"));

        verifyNoInteractions(service);
    }

    @Test 
    void enterVehicle_alreadyParked_returnsConflict() throws Exception {
        when(service.enterVehicle(1, "123가4567"))
            .thenThrow(new ParkingException(ParkingFailure.VEHICLE_ALREADY_PARKED, "Vehicle already parked: 123가4567"));

        mockMvc.perform(
            post("/lots/1/parking_sessions")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"plate_number\":\"123가4567\"}")
            )
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.error_code").value("VEHICLE_ALREADY_PARKED"))
            .andExpect(jsonPath("$.msg").value("Vehicle already parked: 123가4567"));

        verify(service).enterVehicle(1, "123가4567");
    }

    @Test 
    void enterVehicle_lotFull_returnsConflict() throws Exception {
        when(service.enterVehicle(1, "123가4567"))
            .thenThrow(new ParkingException(ParkingFailure.LOT_FULL, "Parking lot is full: 1"));

        mockMvc.perform(
            post("/lots/1/parking_sessions")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"plate_number\":\"123가4567\"}")
            )
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.error_code").value("PARKING_LOT_FULL"))
            .andExpect(jsonPath("$.msg").value("Parking lot is full: 1"));

        verify(service).enterVehicle(1, "123가4567");
    }

    @Test 
    void exitVehicle_returnsDurationAndFee() throws Exception {
        when(service.exitVehicle(1, "123가4567"))
            .thenReturn(new ParkingExitResult(95L, 7000L));

        mockMvc.perform(
            post("/lots/1/parking_sessions/exit")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"plate_number\":\"123가4567\"}")
            )
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.parking_duration_min").value(95))
            .andExpect(jsonPath("$.parking_fee_krw").value(7000));

        verify(service).exitVehicle(1, "123가4567");
    }

    @Test 
    void exitVehicle_invalidPlate_returnsBadRequest() throws Exception {
        mockMvc.perform(
            post("/lots/1/parking_sessions/exit")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"plate_number\":\"ABC123\"}")
            )
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.error_code").value("PLATE_NUMBER_INVALID"))
            .andExpect(jsonPath("$.msg").value("Invalid plate number"));

        verifyNoInteractions(service);
    }

    @Test 
    void exitVehicle_alreadyExited_returnsConflict() throws Exception {
        when(service.exitVehicle(1, "123가4567"))
            .thenThrow(new ParkingException(ParkingFailure.SESSION_ALREADY_CLOSED, "Vehicle already exited: 123가4567"));

        mockMvc.perform(
            post("/lots/1/parking_sessions/exit")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"plate_number\":\"123가4567\"}")
            )
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.error_code").value("PARKING_SESSION_ALREADY_EXITED"))
            .andExpect(jsonPath("$.msg").value("Vehicle already exited: 123가4567"));

        verify(service).exitVehicle(1, "123가4567");
        
    }

    @Test 
    void getParkingSession_returnsActiveSession() throws Exception{
        when(service.getParkingSession(1, 130L))
            .thenReturn(new ParkingSessionSnapshot(
                130L, 
                "123가4567", 
                Instant.parse("2026-11-05T10:00:00Z"), 
                null, 
                null 
            ));

            mockMvc.perform(get("/lots/1/parking_sessions/130"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.session_id").value(130))
                .andExpect(jsonPath("$.plate_number").value("123가4567"))
                .andExpect(jsonPath("$.entry_time").value("2026-11-05T10:00:00Z"))
                .andExpect(jsonPath("$.exit_time").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.parking_fee_krw").value(org.hamcrest.Matchers.nullValue()));

            verify(service).getParkingSession(1, 130L);

    }

    @Test 
    void getParkingSession_returnsClosedSession() throws Exception {
        when(service.getParkingSession(1, 130L))
            .thenReturn(new ParkingSessionSnapshot(
                130L, 
                "123가4567", 
                Instant.parse("2026-11-05T10:00:00Z"), 
                Instant.parse("2026-11-05T11:35:00Z"), 
                7000L 
            ));

            mockMvc.perform(get("/lots/1/parking_sessions/130"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.session_id").value(130))
                .andExpect(jsonPath("$.plate_number").value("123가4567"))
                .andExpect(jsonPath("$.entry_time").value("2026-11-05T10:00:00Z"))
                .andExpect(jsonPath("$.exit_time").value("2026-11-05T11:35:00Z"))
                .andExpect(jsonPath("$.parking_fee_krw").value(7000));

            verify(service).getParkingSession(1, 130L);
    }

    @Test 
    void getParkingSession_sessionNotFound_returnsNotFound() throws Exception {
        when(service.getParkingSession(1, 999L))
            .thenThrow(new ParkingException(ParkingFailure.SESSION_NOT_FOUND, "Parking session not found: 999"));

        mockMvc.perform(get("/lots/1/parking_sessions/999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error_code").value("PARKING_SESSION_NOT_FOUND"))
                .andExpect(jsonPath("$.msg").value("Parking session not found: 999"));

        verify(service).getParkingSession(1, 999L);
    }

    @Test 
    void getParkingHistory_returnsSEssionList() throws Exception {
        List<ParkingSessionSnapshot> result = new ArrayList<>();
        result.add(
            new ParkingSessionSnapshot(
                101L, 
                "123가4567", 
                Instant.parse("2026-11-01T09:00:00Z"), 
                Instant.parse("2026-11-01T10:00:00Z"), 
                3000L 
            )
        );

        result.add(
            new ParkingSessionSnapshot(
                130L, 
                "123가4567", 
                Instant.parse("2026-11-05T10:00:00Z"), 
                null, 
                null 
            )
        );

        when(service.getParkingHistory(1, "123가4567"))
            .thenReturn(result);

        mockMvc.perform(
            get("/lots/1/parking_sessions")
            .queryParam("plate_number", "123가4567")
            )
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(2))
            .andExpect(jsonPath("$[0].session_id").value(101))
            .andExpect(jsonPath("$[1].session_id").value(130))
            .andExpect(jsonPath("$[0].plate_number").value("123가4567"))
            .andExpect(jsonPath("$[1].plate_number").value("123가4567"))
            .andExpect(jsonPath("$[0].entry_time").value("2026-11-01T09:00:00Z"))
            .andExpect(jsonPath("$[1].entry_time").value("2026-11-05T10:00:00Z"))
            .andExpect(jsonPath("$[0].exit_time").value("2026-11-01T10:00:00Z"))
            .andExpect(jsonPath("$[1].exit_time").value(org.hamcrest.Matchers.nullValue()))
            .andExpect(jsonPath("$[0].parking_fee_krw").value(3000))
            .andExpect(jsonPath("$[1].parking_fee_krw").value(org.hamcrest.Matchers.nullValue()));

        verify(service).getParkingHistory(1, "123가4567");

    }

    @Test 
    void getParkingHistory_invalidPlate_returnsBadRequest() throws Exception {
        mockMvc.perform(get("/lots/1/parking_sessions")
            .queryParam("plate_number", "ABC123")
            )
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error_code").value("PLATE_NUMBER_INVALID"))
                .andExpect(jsonPath("$.msg").value("Invalid plate number"));

        verifyNoInteractions(service);
    }

    @Test 
    void getParkingHistory_missingPlate_returnsBadRequest() throws Exception {
        mockMvc.perform(get("/lots/1/parking_sessions"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error_code").value("PLATE_NUMBER_INVALID"))
                .andExpect(jsonPath("$.msg").value("Missing required plate_number parameter"));

        verifyNoInteractions(service);
    }

}
