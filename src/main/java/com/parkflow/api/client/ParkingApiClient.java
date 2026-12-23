package com.parkflow.api.client;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;

import com.parkflow.api.dto.ErrorResponse;
import com.parkflow.api.dto.FloorSummaryResponse;
import com.parkflow.api.dto.ParkingSessionResponse;
import com.parkflow.api.dto.ParkingSpaceResponse;
import com.parkflow.api.dto.SpaceSummaryResponse;
import com.parkflow.api.dto.UpdateLicensePlateRequest;
import com.parkflow.api.dto.VehicleEntryRequest;
import com.parkflow.api.dto.VehicleEntryResponse;
import com.parkflow.api.dto.VehicleExitRequest;
import com.parkflow.api.dto.VehicleExitResponse;
import com.parkflow.api.exception.ParkingApiException;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.core.JacksonException;

public class ParkingApiClient {
    private final HttpClient httpClient;
    private final JsonMapper jsonMapper;
    private final URI baseUri;
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(5);

    public ParkingApiClient(HttpClient httpClient, JsonMapper jsonMapper, URI baseUri) {
        this.httpClient = httpClient;
        this.jsonMapper = jsonMapper;
        this.baseUri = baseUri;
    }

    private ParkingApiException buildApiException(HttpResponse<String> response) {
        int status = response.statusCode();
        try{
            //Deserialization
            ErrorResponse err = jsonMapper.readValue(response.body(), ErrorResponse.class);
            if(err != null
            && err.errorCode() != null && !err.errorCode().isBlank() 
            && err.msg() != null && !err.msg().isBlank()) {
                return new ParkingApiException(
                    status,
                    err.errorCode(),
                    err.msg()
                );
            }

        }catch(JacksonException exception) {
            // Fall through to the fallback response
        
        }
        return new ParkingApiException(
            status,
            "UNEXPECTED_HTTP_RESPONSE",
            "Unexpected http response: " + status
        );     
    }

    private HttpRequest.Builder adminRequestBuilder(
        String path,
        String adminKey
    ) {
        return HttpRequest.newBuilder()
            .uri(baseUri.resolve(path))
            .header("Authorization", "Bearer " + adminKey)
            .timeout(REQUEST_TIMEOUT);
        
    }

    public void verifyAdminKey(String adminKey) 
    throws ParkingApiException,IOException,InterruptedException{
        HttpRequest request = adminRequestBuilder(
            "/admin/auth/verify", 
            adminKey
            )
            .GET()
            .build();

            HttpResponse<String> response = httpClient.send(
                request, 
                HttpResponse.BodyHandlers.ofString()
            );

            if(response.statusCode() == 204) {
                return;
            }

            throw buildApiException(response);
    }

    public SpaceSummaryResponse getSpaceSummary(int lotId) 
        throws ParkingApiException, IOException, InterruptedException{

        HttpRequest request = HttpRequest.newBuilder()
            .uri(baseUri.resolve("/lots/" + lotId + "/space/summary"))
            .timeout(REQUEST_TIMEOUT)
            .GET()
            .build();

        HttpResponse<String> response = httpClient.send(
                request,
                HttpResponse.BodyHandlers.ofString()   
        );

        int status = response.statusCode();

        if(status == 200) {
            return jsonMapper.readValue(
                response.body(),
                SpaceSummaryResponse.class
            );

        }

        throw buildApiException(response);
    }

    public VehicleEntryResponse enterVehicle(int lotId, VehicleEntryRequest entryRequest) 
        throws ParkingApiException, IOException, InterruptedException{

        String json = jsonMapper.writeValueAsString(entryRequest);
        
        HttpRequest request = HttpRequest.newBuilder()
            .uri(baseUri.resolve("/lots/" + lotId + "/parking_sessions"))
            .header("Content-Type", "application/json")
            .timeout(REQUEST_TIMEOUT)
            .POST(HttpRequest.BodyPublishers.ofString(json))
            .build();
        
        HttpResponse<String> response = httpClient.send(
            request,
            HttpResponse.BodyHandlers.ofString()
        );

        int status = response.statusCode();

        if(status == 201) {
            return jsonMapper.readValue(
                response.body(), 
                VehicleEntryResponse.class
            );
        }

        throw buildApiException(response);
    }

    public VehicleExitResponse exitVehicle(int lotId, VehicleExitRequest exitRequest) 
        throws ParkingApiException, IOException, InterruptedException{
        
        String json = jsonMapper.writeValueAsString(exitRequest);

        HttpRequest request = HttpRequest.newBuilder()
            .uri(baseUri.resolve("/lots/" + lotId + "/parking_sessions/exit"))
            .header("Content-Type", "application/json")
            .timeout(REQUEST_TIMEOUT)
            .POST(HttpRequest.BodyPublishers.ofString(json))
            .build();

        HttpResponse<String> response = httpClient.send(
            request, 
            HttpResponse.BodyHandlers.ofString()
        );

        int status = response.statusCode();

        if(status == 200) {
            return jsonMapper.readValue(
                response.body(), 
                VehicleExitResponse.class
            );
        }

        throw buildApiException(response);
    }

    public ParkingSessionResponse updatePlateNumber(
        int lotId,
        long sessionId,
        UpdateLicensePlateRequest updateRequest, 
        String adminKey
    )
        throws ParkingApiException, IOException, InterruptedException {
        
        String json = jsonMapper.writeValueAsString(updateRequest);
        HttpRequest request = adminRequestBuilder(
            "/lots/" + lotId + "/parking_sessions/" + sessionId, 
            adminKey
        )
        .header("Content-Type", "application/json")
        .method("PATCH", HttpRequest.BodyPublishers.ofString(json))
        .build();

        HttpResponse<String> response = httpClient.send(
            request, 
            HttpResponse.BodyHandlers.ofString()
        );

        if(response.statusCode() == 200) {
            return jsonMapper.readValue(
                response.body(), 
                ParkingSessionResponse.class
            );
        }

        throw buildApiException(response);
    }

    public ParkingSpaceResponse reassignParkingSpace(
        int lotId,
        long sessionId,
        String adminKey
    ) 
        throws ParkingApiException, IOException, InterruptedException {
    
        HttpRequest request = adminRequestBuilder(
            "/lots/" + lotId + "/parking_sessions/" + sessionId + "/reallocate", 
            adminKey
        )
        .POST(HttpRequest.BodyPublishers.noBody())
        .build();

        HttpResponse<String> response = httpClient.send(
            request, 
            HttpResponse.BodyHandlers.ofString()
        );

        if(response.statusCode() == 200) {
            return jsonMapper.readValue(
                response.body(), 
                ParkingSpaceResponse.class
            );
        }

        throw buildApiException(response);
    }

    public ParkingSessionResponse getParkingSession(int lotId, long sessionId) 
        throws ParkingApiException, IOException, InterruptedException{
        
        HttpRequest request = HttpRequest.newBuilder()
            .uri(baseUri.resolve("/lots/" + lotId + "/parking_sessions/" + sessionId))
            .timeout(REQUEST_TIMEOUT)
            .GET()
            .build();

        HttpResponse<String> response = httpClient.send(
            request,
            HttpResponse.BodyHandlers.ofString()
        );

        int status = response.statusCode();

        if(status == 200) {
            return jsonMapper.readValue(
                response.body(), 
                ParkingSessionResponse.class
            );
        }

        throw buildApiException(response);
    }

    public List<ParkingSessionResponse> getParkingHistory(int lotId, String plateNumber)
        throws ParkingApiException, IOException, InterruptedException {
        
        String encodedPlateNumber = URLEncoder.encode(
            plateNumber,
            StandardCharsets.UTF_8
        );
        HttpRequest request = HttpRequest.newBuilder()
            .uri(baseUri.resolve("/lots/" + lotId + "/parking_sessions?plate_number=" + encodedPlateNumber))
            .timeout(REQUEST_TIMEOUT)
            .GET()
            .build();

        HttpResponse<String> response = httpClient.send(
            request, 
            HttpResponse.BodyHandlers.ofString()
        );

        int status = response.statusCode();

        if(status == 200) {
            return jsonMapper.readValue(
                response.body(), 
                new TypeReference<List<ParkingSessionResponse>>() {}
            );
        }

        throw buildApiException(response);
    }
    
    public List<FloorSummaryResponse> getFloorSummaries(
        int lotId,
        String adminKey
    ) 
        throws ParkingApiException, IOException, InterruptedException{
        
        HttpRequest request = adminRequestBuilder(
            "/lots/" + lotId + "/floors", 
            adminKey
            )
            .GET()
            .build();

        HttpResponse<String> response = httpClient.send(
            request, 
            HttpResponse.BodyHandlers.ofString()
        );

        if(response.statusCode() == 200) {
            return jsonMapper.readValue(
                response.body(), 
                new TypeReference<List<FloorSummaryResponse>>() {}
            );
        }
        
        throw buildApiException(response);
    }

    public List<ParkingSpaceResponse> getFloorSpaces(
        int lotId, 
        int floorNumber,
        String adminKey
    ) 
        throws ParkingApiException, IOException, InterruptedException{
        
        HttpRequest request = adminRequestBuilder(
            "/lots/" + lotId + "/floors/" + floorNumber + "/spaces", 
            adminKey
            )
            .GET()
            .build();

        HttpResponse<String> response = httpClient.send(
            request, 
            HttpResponse.BodyHandlers.ofString()
        );

        if(response.statusCode() == 200) {
            return jsonMapper.readValue(
                response.body(), 
                new TypeReference<List<ParkingSpaceResponse>>() {}
            );
        }
            
        throw buildApiException(response);
    }

    public void deleteParkingSession(
        int lotId,
        long sessionId,
        String adminKey
    )
        throws ParkingApiException, IOException, InterruptedException {

        HttpRequest request = adminRequestBuilder(
            "/lots/" + lotId + "/parking_sessions/" + sessionId, 
            adminKey
        )
        .DELETE()
        .build();

        HttpResponse<String> response = httpClient.send(
            request, 
            HttpResponse.BodyHandlers.ofString()
        );

        if(response.statusCode() == 204) {
            return;
        }

        throw buildApiException(response);
    }
}
