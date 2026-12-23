package com.parkflow.api.controller;

import org.springframework.web.bind.annotation.RestController;

import com.parkflow.api.dto.FloorSummaryResponse;
import com.parkflow.api.dto.ParkingSessionResponse;
import com.parkflow.api.dto.ParkingSpaceResponse;
import com.parkflow.api.dto.SpaceSummaryResponse;
import com.parkflow.api.dto.UpdateLicensePlateRequest;
import com.parkflow.api.dto.VehicleEntryRequest;
import com.parkflow.api.dto.VehicleEntryResponse;
import com.parkflow.api.dto.VehicleExitRequest;
import com.parkflow.api.dto.VehicleExitResponse;
import com.parkflow.domain.FloorSummary;
import com.parkflow.domain.ParkingEntryResult;
import com.parkflow.domain.ParkingExitResult;
import com.parkflow.domain.ParkingSessionSnapshot;
import com.parkflow.domain.ParkingSpaceSnapshot;
import com.parkflow.domain.SpaceSummary;
import com.parkflow.service.ParkingService;
import com.parkflow.validation.LicensePlateRules;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

import org.springframework.web.bind.annotation.RequestMapping;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;





@RestController 
@RequestMapping("/lots/{lotId}")
public class ParkingRestController {

    private final ParkingService service;

    public ParkingRestController(ParkingService service) {
        this.service = service;

    }

    @PostMapping("/parking_sessions")
    public ResponseEntity<VehicleEntryResponse> enterVehicle(@PathVariable int lotId, @Valid @RequestBody VehicleEntryRequest request) {
        ParkingEntryResult result = service.enterVehicle(lotId, request.plateNumber());
        VehicleEntryResponse response = VehicleEntryResponse.from(lotId, result);

        URI location = URI.create(
            "/lots/" + lotId + "/parking_sessions/" + result.sessionId()
        );

        return ResponseEntity.created(location).body(response);
    }

    @PostMapping("/parking_sessions/exit")
    public ResponseEntity<VehicleExitResponse> exitVehicle(@PathVariable int lotId, @Valid @RequestBody VehicleExitRequest request) {
        ParkingExitResult result = service.exitVehicle(lotId, request.plateNumber());
        VehicleExitResponse response = VehicleExitResponse.from(result);
       
        return ResponseEntity.ok(response);
    }

    @PostMapping("/parking_sessions/{sessionId}/reallocate")
    public ParkingSpaceResponse reassignParkingSpace(
        @PathVariable int lotId,
        @PathVariable long sessionId
    ) {
        ParkingSpaceSnapshot snapshot = service.reassignParkingSpace(
            lotId, 
            sessionId
        );

        return ParkingSpaceResponse.from(snapshot);
    }

    @PatchMapping("/parking_sessions/{sessionId}")
    public ParkingSessionResponse updatePlateNumber(
        @PathVariable int lotId,
        @PathVariable long sessionId,
        @Valid @RequestBody UpdateLicensePlateRequest request
    ) {
        ParkingSessionSnapshot snapshot = service.updatePlateNumber(
            lotId, 
            sessionId, 
            request.plateNumber()
        );

        return ParkingSessionResponse.from(snapshot);
    }
    @GetMapping("/space/summary")
    public SpaceSummaryResponse getSpaceSummary(@PathVariable int lotId) {
        SpaceSummary summary = service.getSpaceSummary(lotId);

        return SpaceSummaryResponse.from(summary);
    }
    
    @GetMapping("/parking_sessions/{sessionId}")
    public ParkingSessionResponse getParkingSession(@PathVariable int lotId, @PathVariable long sessionId) {
        ParkingSessionSnapshot snapshot = service.getParkingSession(lotId, sessionId);

        return ParkingSessionResponse.from(snapshot);
    }
    
    @GetMapping("/parking_sessions")
    public List<ParkingSessionResponse> getParkingHistory(
        @PathVariable int lotId, 
        @RequestParam("plate_number") 
        @NotBlank 
        @Pattern (regexp = LicensePlateRules.PLATE_REGEX)
        String plateNumber
    ) {
        List<ParkingSessionSnapshot> snapshots = service.getParkingHistory(lotId, plateNumber);
        List<ParkingSessionResponse> response = new ArrayList<>();

        for(ParkingSessionSnapshot s : snapshots) {
            response.add(
                ParkingSessionResponse.from(s)
            );

        }
        return response;
    }
    
    @GetMapping("/floors")
    public List<FloorSummaryResponse> getFloorSummaries(@PathVariable int lotId) {
        List<FloorSummary> summaries = service.getFloorSummaries(lotId);
        List<FloorSummaryResponse> response = new ArrayList<>();
        for(FloorSummary summary : summaries) {
            response.add(FloorSummaryResponse.from(summary));
        }
        return response;
    }

    @GetMapping("/floors/{floorNumber}/spaces")
    public List<ParkingSpaceResponse> getFloorSpaces(@PathVariable int lotId, @PathVariable int floorNumber) {
        List<ParkingSpaceSnapshot> snapshots = service.getFloorSpaces(lotId, floorNumber);
        List<ParkingSpaceResponse> response = new ArrayList<>();
        for(ParkingSpaceSnapshot snapshot : snapshots) {
            response.add(ParkingSpaceResponse.from(snapshot));
        }
        return response;
    } 
    
    @DeleteMapping("/parking_sessions/{sessionId}")
    public ResponseEntity<Void> deleteParkingSession(
        @PathVariable int lotId,
        @PathVariable long sessionId
    ) {
        service.deleteParkingSession(lotId, sessionId);

        return ResponseEntity.noContent().build();
    }
}