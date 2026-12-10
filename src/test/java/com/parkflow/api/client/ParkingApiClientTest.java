package com.parkflow.api.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.io.IOException;
import java.net.InetSocketAddress;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.parkflow.api.dto.ParkingSessionResponse;
import com.parkflow.api.dto.SpaceSummaryResponse;
import com.parkflow.api.dto.VehicleEntryRequest;
import com.parkflow.api.dto.VehicleEntryResponse;
import com.parkflow.api.dto.VehicleExitRequest;
import com.parkflow.api.dto.VehicleExitResponse;
import com.parkflow.api.exception.ParkingApiException;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.json.JsonMapper;

public class ParkingApiClientTest {
    private HttpServer server;
    private ParkingApiClient client;
    private JsonMapper mapper;

    @BeforeEach 
    void setUp() throws Exception {
        server = HttpServer.create(
            new InetSocketAddress("127.0.0.1", 0),
            0
        );

        HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(3))
            .build();

        mapper = JsonMapper.builder()
            .propertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE)
            .build();

        URI baseUri = URI.create("http://127.0.0.1:" + server.getAddress().getPort());

        client = new ParkingApiClient(httpClient, mapper, baseUri);
    }

    @AfterEach 
    void tearDown() {
        if(server != null) {
            server.stop(0);
        }
    }

    private void sendJsonResponse(
        HttpExchange exchange,
        int status,
        String json
    ) throws IOException{

        byte[] body = json.getBytes(StandardCharsets.UTF_8);

        exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(status, body.length);
                try(var output = exchange.getResponseBody()) {
                    output.write(body);
                }
    }

    @Test 
    void getSpaceSummary_returnsExpectedCounts() throws Exception {
        AtomicReference<String> receivedMethod = new AtomicReference<>();

        String json = """
            {
                "total_space_count": 45,
                "occupied_space_count": 10,
                "available_space_count": 35
            }
        """;

        server.createContext(
            "/lots/1/space/summary",
            exchange ->
            {
                receivedMethod.set(exchange.getRequestMethod());
                sendJsonResponse(exchange, 200, json);
            }
        );

        server.start();
        SpaceSummaryResponse response = client.getSpaceSummary(1);

        assertEquals("GET", receivedMethod.get());
        assertEquals(45, response.totalSpaceCount());
        assertEquals(10, response.occupiedSpaceCount());
        assertEquals(35, response.availableSpaceCount());
    }

    @Test 
    void getSpaceSummary_throwsException_whenLotNotFound() throws Exception {
        AtomicReference<String> receivedMethod = new AtomicReference<>();

        String json = """
        {
            "error_code": "PARKING_LOT_NOT_FOUND",
            "msg": "The specified lot does not exist"
        }
        """;

        server.createContext(
            "/lots/999/space/summary",
            exchange -> 
            {
                receivedMethod.set(exchange.getRequestMethod());
                sendJsonResponse(exchange, 404, json);

            }
            
        );

        server.start();
        
        ParkingApiException exception = assertThrows(
            ParkingApiException.class,
            () -> client.getSpaceSummary(999)
        );
        
        assertEquals("GET", receivedMethod.get());
        assertEquals(404, exception.getStatusCode());
        assertEquals("PARKING_LOT_NOT_FOUND", exception.getErrorCode());
       
    }

    @Test
    void enterVehicle_throwsException_whenVehicleAlreadyParked() throws Exception{
        AtomicReference<String> receivedMethod = new AtomicReference<>();
        AtomicReference<String> receivedContentType = new AtomicReference<>();
        AtomicReference<String> receivedRequestBody = new AtomicReference<>();
        
        String json = """
        {
            "error_code": "VEHICLE_ALREADY_PARKED",
            "msg": "This vehicle is already parked."
        }
        """;

        server.createContext(
            "/lots/1/parking_sessions",
            exchange -> {
                receivedMethod.set(exchange.getRequestMethod());
                receivedContentType.set(exchange.getRequestHeaders().getFirst("Content-Type"));
                byte[] requestBytes = exchange.getRequestBody().readAllBytes();
                String requestBody = new String(
                    requestBytes,
                    StandardCharsets.UTF_8
                );
                receivedRequestBody.set(requestBody);
                sendJsonResponse(exchange, 409, json);
            }
        );

        server.start();

        ParkingApiException exception = assertThrows(
            ParkingApiException.class, 
            () -> client.enterVehicle(1, new VehicleEntryRequest("123가4567"))
        );

        VehicleEntryRequest receivedRequest = mapper.readValue(
            receivedRequestBody.get(),
            VehicleEntryRequest.class
        );

        assertEquals("POST", receivedMethod.get());
        assertEquals("application/json", receivedContentType.get());
        assertEquals("123가4567", receivedRequest.plateNumber());
        assertEquals(409, exception.getStatusCode());
        assertEquals("VEHICLE_ALREADY_PARKED", exception.getErrorCode());
    }

    @Test 
    void enterVehicle_returnsCreatedSession() throws Exception{
        AtomicReference<String> receivedMethod = new AtomicReference<>();
        AtomicReference<String> receivedContentType = new AtomicReference<>();
        AtomicReference<String> receivedRequestBody = new AtomicReference<>();

        String json = """
            {
                "lot_id": 1,
                "session_id": 130
            }
        """;

        server.createContext(
            "/lots/1/parking_sessions",
            exchange ->
            {
                receivedMethod.set(exchange.getRequestMethod());
                receivedContentType.set(exchange.getRequestHeaders().getFirst("Content-Type"));
                byte[] requestBytes = exchange.getRequestBody().readAllBytes();

                String requestBody = new String(
                    requestBytes,
                    StandardCharsets.UTF_8
                );
                receivedRequestBody.set(requestBody);
                exchange.getResponseHeaders().set(
                    "Location",
                    "/lots/1/parking_sessions/130"
                );

                sendJsonResponse(exchange, 201, json);
            }
        );
        server.start();

        VehicleEntryResponse response = 
            client.enterVehicle(1, new VehicleEntryRequest("123가4567"));
        
        VehicleEntryRequest receivedRequest = mapper.readValue(
            receivedRequestBody.get(), 
            VehicleEntryRequest.class
        );

        assertEquals("POST", receivedMethod.get());
        assertEquals("application/json", receivedContentType.get());
        assertEquals("123가4567", receivedRequest.plateNumber());
        assertEquals(1, response.lotId());
        assertEquals(130, response.sessionId());
    }

    @Test 
    void getParkingHistory_returnsMultipleSessions() throws Exception {
        AtomicReference<String> receivedMethod = new AtomicReference<>();
        AtomicReference<String> receivedQueryParam = new AtomicReference<>();

        String json = """
            [
                {
                    "session_id": 130,
                    "plate_number": "123가4567",
                    "entry_time": "2026-11-05T10:00:00Z",
                    "exit_time": "2026-11-05T11:35:00Z",
                    "parking_fee_krw": 7000
                },
                {
                    "session_id": 145,
                    "plate_number": "123가4567",
                    "entry_time": "2026-11-06T14:00:00Z",
                    "exit_time": null,
                    "parking_fee_krw": null
                }
            ]
        """;

        server.createContext(
            "/lots/1/parking_sessions",
            exchange ->
            {
                receivedMethod.set(exchange.getRequestMethod());
                receivedQueryParam.set(exchange.getRequestURI().getRawQuery());
                sendJsonResponse(exchange, 200, json);
            }
        );

        server.start();

        List<ParkingSessionResponse> response = client.getParkingHistory(
            1,
            "123가4567"
        );

        String expectedQuery = "plate_number=" + 
            URLEncoder.encode("123가4567", StandardCharsets.UTF_8);

        assertEquals("GET", receivedMethod.get());
        assertEquals(expectedQuery, receivedQueryParam.get());
        assertEquals(2, response.size());

        ParkingSessionResponse r1 = response.get(0);
        ParkingSessionResponse r2 = response.get(1);

        assertEquals(130, r1.sessionId());
        assertEquals("123가4567", r1.plateNumber());
        assertEquals(Instant.parse("2026-11-05T10:00:00Z"), r1.entryTime());
        assertEquals(Instant.parse("2026-11-05T11:35:00Z"), r1.exitTime());
        assertEquals(7000, r1.parkingFeeKrw());

        assertEquals(145, r2.sessionId());
        assertEquals("123가4567", r2.plateNumber());
        assertEquals(Instant.parse("2026-11-06T14:00:00Z"), r2.entryTime());
        assertNull(r2.exitTime());
        assertNull(r2.parkingFeeKrw());
    }

    @Test 
    void getParkingHistory_returnsEmptyList_whenNoHistory() throws Exception {
        AtomicReference<String> receivedMethod = new AtomicReference<>();
        AtomicReference<String> receivedQueryParam = new AtomicReference<>();

        String json = "[]";

        server.createContext(
            "/lots/1/parking_sessions",
            exchange -> 
            {
                receivedMethod.set(exchange.getRequestMethod());
                receivedQueryParam.set(exchange.getRequestURI().getRawQuery());
                sendJsonResponse(exchange, 200, json);
            }
        );

        server.start();

        List<ParkingSessionResponse> response = client.getParkingHistory(
            1, 
            "123가4567"    
        );

        String expectedQuery = "plate_number=" + 
            URLEncoder.encode("123가4567", StandardCharsets.UTF_8);

        assertEquals("GET", receivedMethod.get());
        assertEquals(expectedQuery, receivedQueryParam.get());
        assertNotNull(response);
        assertTrue(response.isEmpty());

    }

    @Test 
    void exitVehicle_returnsDurationAndFee() throws Exception{
        AtomicReference<String> receivedMethod = new AtomicReference<>();
        AtomicReference<String> receivedRequestBody = new AtomicReference<>();
        AtomicReference<String> receivedContentType = new AtomicReference<>();

        String json = """
            {
                "parking_duration_min": 95,
                "parking_fee_krw": 7000
            }
        """;

        server.createContext(
            "/lots/1/parking_sessions/exit",
            exchange -> 
            {   
                receivedMethod.set(exchange.getRequestMethod());
                receivedContentType.set(exchange.getRequestHeaders().getFirst("Content-Type"));
                byte[] requestBytes = exchange.getRequestBody().readAllBytes();

                String requestBody = new String(
                    requestBytes,
                    StandardCharsets.UTF_8
                );

                receivedRequestBody.set(requestBody);
                sendJsonResponse(exchange, 200, json);
            }
        );

        server.start();

        VehicleExitResponse response = client.exitVehicle(1, new VehicleExitRequest("123가4567"));

        VehicleExitRequest receivedRequest = mapper.readValue(
            receivedRequestBody.get(), 
            VehicleExitRequest.class
        );

        assertEquals("POST", receivedMethod.get());
        assertEquals("application/json", receivedContentType.get());
        assertEquals("123가4567", receivedRequest.plateNumber());
        assertEquals(95, response.parkingDurationMin());
        assertEquals(7000, response.parkingFeeKrw());
    }

    @Test 
    void getParkingSession_returnsActiveSession() throws Exception{
        AtomicReference<String> receivedMethod = new AtomicReference<>();

        String json = """
            {
                "session_id": 130,
                "plate_number": "123가4567",
                "entry_time": "2026-11-05T10:00:00Z",
                "exit_time": null,
                "parking_fee_krw": null
            }
        """;

        server.createContext(
            "/lots/1/parking_sessions/130",
            exchange ->
            {
                receivedMethod.set(exchange.getRequestMethod());
                sendJsonResponse(exchange, 200, json);
            }
        );

        server.start();

        ParkingSessionResponse response = client.getParkingSession(1, 130);

        assertEquals("GET", receivedMethod.get());
        assertEquals(130, response.sessionId());
        assertEquals("123가4567", response.plateNumber());
        assertEquals(Instant.parse("2026-11-05T10:00:00Z"), response.entryTime());
        assertNull(response.exitTime());
        assertNull(response.parkingFeeKrw());
    }

    @Test 
    void getParkingSession_returnsClosedSession() throws Exception{
        AtomicReference<String> receivedMethod = new AtomicReference<>();

        String json = """
            {
                "session_id": 130,
                "plate_number": "123가4567",
                "entry_time": "2026-11-05T10:00:00Z",
                "exit_time": "2026-11-05T11:35:00Z",
                "parking_fee_krw": 7000
            }
        """;

        server.createContext(
            "/lots/1/parking_sessions/130",
            exchange -> 
            {
                receivedMethod.set(exchange.getRequestMethod());
                sendJsonResponse(exchange, 200, json);
            }
        );

        server.start();

        ParkingSessionResponse response = client.getParkingSession(1, 130);

        assertEquals("GET", receivedMethod.get());
        assertEquals(130, response.sessionId());
        assertEquals("123가4567", response.plateNumber());
        assertEquals(Instant.parse("2026-11-05T10:00:00Z"), response.entryTime());
        assertEquals(Instant.parse("2026-11-05T11:35:00Z"), response.exitTime());
        assertEquals(7000, response.parkingFeeKrw());
    }

    @Test 
    void getSpaceSummary_throwsException_whenRequestTimesOut() throws Exception{
        server.createContext(
            "/lots/1/space/summary",
            exchange -> 
            {
                try {
                    Thread.sleep(7000);
                }catch(InterruptedException e) {
                    Thread.currentThread().interrupt();

                }finally{
                    exchange.close();
                }
            }
        );

        server.start();

        assertThrows(
            HttpTimeoutException.class,
            () -> client.getSpaceSummary(1)
        );
    }
    
}
