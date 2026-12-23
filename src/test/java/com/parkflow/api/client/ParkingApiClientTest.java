package com.parkflow.api.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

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
import com.parkflow.domain.ParkingSpaceState;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.json.JsonMapper;

class ParkingApiClientTest {
    private static final String PLATE_NUMBER = "123가4567";
    private static final String SESSIONS_PATH = "/lots/1/parking_sessions";
    private static final String SUMMARY_PATH = "/lots/1/space/summary";
    private static final Instant ENTRY_TIME = Instant.parse("2026-11-05T10:00:00Z");
    private static final Instant EXIT_TIME = Instant.parse("2026-11-05T11:35:00Z");

    private static final String ADMIN_KEY = "test-admin-key";
    private static final String ADMIN_AUTH_PATH = "/admin/auth/verify";

    private HttpServer server;
    private ExecutorService serverExecutor;
    private HttpClient httpClient;
    private ParkingApiClient client;
    private JsonMapper mapper;
    private final AtomicReference<ReceivedRequest> receivedRequest = new AtomicReference<>();
    private final CountDownLatch releaseResponse = new CountDownLatch(1);

    private record ReceivedRequest(
        String method, 
        String path, 
        String rawQuery, 
        String contentType, 
        String authorization,
        String body
    ) {}

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        serverExecutor = Executors.newSingleThreadExecutor();
        server.setExecutor(serverExecutor);

        httpClient = HttpClient.newBuilder()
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
        releaseResponse.countDown();
        if (server != null) {
            server.stop(0);
        }
        if (serverExecutor != null) {
            serverExecutor.shutdownNow();
        }
        if (httpClient != null) {
            httpClient.close();
        }
    }

    private void captureRequest(HttpExchange exchange) throws IOException {
        receivedRequest.set(new ReceivedRequest(
            exchange.getRequestMethod(),
            exchange.getRequestURI().getRawPath(),
            exchange.getRequestURI().getRawQuery(),
            exchange.getRequestHeaders().getFirst("Content-Type"),
            exchange.getRequestHeaders().getFirst("Authorization"),
            new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)
        ));
    }

    private void stubResponse(int status, String json) {
        // Capture the actual request path rather than relying on prefix matching
        // by HttpServer.createContext(). Assertions stay on the test thread.
        server.createContext("/", exchange -> {
            try {
                captureRequest(exchange);
                if (status == 201) {
                    exchange.getResponseHeaders().set("Location", SESSIONS_PATH + "/130");
                }
                if(status == 204) {
                    exchange.sendResponseHeaders(status, -1);
                    return;
                }
                byte[] body = json.getBytes(StandardCharsets.UTF_8);

                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(status, body.length);
                try (var output = exchange.getResponseBody()) {
                    output.write(body);
                }
            } finally {
                exchange.close();
            }
        });
        server.start();
    }

    private ReceivedRequest assertRequest(String method, String path, String rawQuery) {
        ReceivedRequest request = receivedRequest.get();
        assertNotNull(request, "Expected an HTTP request");
        assertEquals(method, request.method());
        assertEquals(path, request.path());
        assertEquals(rawQuery, request.rawQuery());
        return request;
    }

    private ReceivedRequest assertAdminRequest(
        String method, 
        String path
    ) {
        ReceivedRequest request = assertRequest(
            method, 
            path,
            null
        );
        
        assertEquals(
            "Bearer " + ADMIN_KEY, 
            request.authorization()
        );

        return request;
    }

    private void assertPlatePost(String path) {
        ReceivedRequest request = assertRequest("POST", path, null);
        assertEquals("application/json", request.contentType());
        Map<String, String> body = mapper.readValue(
            request.body(), new TypeReference<Map<String, String>>() {}
        );
        assertEquals(Map.of("plate_number", PLATE_NUMBER), body);
    }

    private String encodedPlateQuery() {
        return "plate_number=" + URLEncoder.encode(PLATE_NUMBER, StandardCharsets.UTF_8);
    }

    private void assertApiError(
        ParkingApiException exception, int status, String code, String message
    ) {
        assertEquals(status, exception.getStatusCode());
        assertEquals(code, exception.getErrorCode());
        assertEquals(message, exception.getMessage());
    }

    @Test
    void getSpaceSummary_returnsExpectedCounts() throws Exception {
        stubResponse(200, """
            {"total_space_count":45,"occupied_space_count":10,"available_space_count":35}
            """);

        SpaceSummaryResponse response = client.getSpaceSummary(1);

        ReceivedRequest request = assertRequest(
            "GET", 
            SUMMARY_PATH, 
            null
        );
        //check if the authorization keey is not included in public api request
        assertNull(request.authorization());
        assertEquals(new SpaceSummaryResponse(45, 10, 35), response);
    }

    @Test
    void getSpaceSummary_throwsException_whenLotNotFound() {
        stubResponse(404, """
            {"error_code":"PARKING_LOT_NOT_FOUND","msg":"The specified lot does not exist"}
            """);

        ParkingApiException exception = assertThrows(
            ParkingApiException.class, () -> client.getSpaceSummary(999)
        );

        assertRequest("GET", "/lots/999/space/summary", null);
        assertApiError(exception, 404, "PARKING_LOT_NOT_FOUND", "The specified lot does not exist");
    }

    @Test
    void enterVehicle_returnsCreatedSession() throws Exception {
        stubResponse(201, """
            {"lot_id":1,"session_id":130,"floor_number":2,"space_number":3}
            """);

        VehicleEntryResponse response = client.enterVehicle(1, new VehicleEntryRequest(PLATE_NUMBER));

        assertPlatePost(SESSIONS_PATH);
        assertEquals(new VehicleEntryResponse(1, 130L, 2, 3), response);
    }

    @Test
    void enterVehicle_throwsException_whenVehicleAlreadyParked() {
        stubResponse(409, """
            {"error_code":"VEHICLE_ALREADY_PARKED","msg":"This vehicle is already parked."}
            """);

        ParkingApiException exception = assertThrows(
            ParkingApiException.class,
            () -> client.enterVehicle(1, new VehicleEntryRequest(PLATE_NUMBER))
        );

        assertPlatePost(SESSIONS_PATH);
        assertApiError(exception, 409, "VEHICLE_ALREADY_PARKED", "This vehicle is already parked.");
    }

    @Test
    void exitVehicle_returnsDurationAndFee() throws Exception {
        stubResponse(200, """
            {"parking_duration_min":95,"parking_fee_krw":7000}
            """);

        VehicleExitResponse response = client.exitVehicle(1, new VehicleExitRequest(PLATE_NUMBER));

        assertPlatePost(SESSIONS_PATH + "/exit");
        assertEquals(new VehicleExitResponse(95L, 7000L), response);
    }

    @Test
    void exitVehicle_throwsException_whenSessionAlreadyClosed() {
        stubResponse(409, """
            {"error_code":"PARKING_SESSION_ALREADY_EXITED","msg":"Parking session already exited."}
            """);

        ParkingApiException exception = assertThrows(
            ParkingApiException.class,
            () -> client.exitVehicle(1, new VehicleExitRequest(PLATE_NUMBER))
        );

        assertPlatePost(SESSIONS_PATH + "/exit");
        assertApiError(exception, 409, "PARKING_SESSION_ALREADY_EXITED", "Parking session already exited.");
    }

    @Test
    void getParkingSession_returnsActiveSession() throws Exception {
        stubResponse(200, """
            {
                "session_id":130,"plate_number":"123가4567",
                "entry_time":"2026-11-05T10:00:00Z","exit_time":null,
                "parking_fee_krw":null,"floor_number":2,"space_number":3
            }
            """);

        ParkingSessionResponse response = client.getParkingSession(1, 130L);

        assertRequest("GET", SESSIONS_PATH + "/130", null);
        assertEquals(new ParkingSessionResponse(130L, PLATE_NUMBER, ENTRY_TIME, null, null, 2, 3), response);
    }

    @Test
    void getParkingSession_returnsClosedSession() throws Exception {
        stubResponse(200, """
            {
                "session_id":130,"plate_number":"123가4567",
                "entry_time":"2026-11-05T10:00:00Z","exit_time":"2026-11-05T11:35:00Z",
                "parking_fee_krw":7000,"floor_number":2,"space_number":3
            }
            """);

        ParkingSessionResponse response = client.getParkingSession(1, 130L);

        assertRequest("GET", SESSIONS_PATH + "/130", null);
        assertEquals(new ParkingSessionResponse(130L, PLATE_NUMBER, ENTRY_TIME, EXIT_TIME, 7000L, 2, 3), response);
    }

    @Test
    void getParkingHistory_returnsMultipleSessions() throws Exception {
        stubResponse(200, """
            [
                {
                    "session_id":130,"plate_number":"123가4567",
                    "entry_time":"2026-11-05T10:00:00Z","exit_time":"2026-11-05T11:35:00Z",
                    "parking_fee_krw":7000,"floor_number":2,"space_number":3
                },
                {
                    "session_id":145,"plate_number":"123가4567",
                    "entry_time":"2026-11-06T14:00:00Z","exit_time":null,
                    "parking_fee_krw":null,"floor_number":1,"space_number":4
                }
            ]
            """);

        List<ParkingSessionResponse> response = client.getParkingHistory(1, PLATE_NUMBER);

        assertRequest("GET", SESSIONS_PATH, encodedPlateQuery());
        assertEquals(List.of(
            new ParkingSessionResponse(130L, PLATE_NUMBER, ENTRY_TIME, EXIT_TIME, 7000L, 2, 3),
            new ParkingSessionResponse(145L, PLATE_NUMBER,
                Instant.parse("2026-11-06T14:00:00Z"), null, null, 1, 4)
        ), response);
    }

    @Test
    void getParkingHistory_returnsEmptyList_whenNoHistory() throws Exception {
        stubResponse(200, "[]");

        List<ParkingSessionResponse> response = client.getParkingHistory(1, PLATE_NUMBER);

        assertRequest("GET", SESSIONS_PATH, encodedPlateQuery());
        assertEquals(List.of(), response);
    }

    @Test
    void getFloorSummaries_returnsExpectedSummaries() throws Exception {
        stubResponse(200, """
            [
                {"floor_number":1,"space_summary":{
                    "total_space_count":15,"occupied_space_count":15,"available_space_count":0}},
                {"floor_number":2,"space_summary":{
                    "total_space_count":10,"occupied_space_count":3,"available_space_count":7}}
            ]
            """);

        List<FloorSummaryResponse> response = client.getFloorSummaries(1, ADMIN_KEY);

        assertAdminRequest("GET", "/lots/1/floors");
        assertEquals(List.of(
            new FloorSummaryResponse(1, new SpaceSummaryResponse(15, 15, 0)),
            new FloorSummaryResponse(2, new SpaceSummaryResponse(10, 3, 7))
        ), response);
    }

    @Test
    void getFloorSpaces_returnsExpectedSpaces() throws Exception {
        stubResponse(200, """
            [
                {"space_id":16,"floor_number":2,"space_number":1,"current_state":"OCCUPIED"},
                {"space_id":17,"floor_number":2,"space_number":2,"current_state":"AVAILABLE"}
            ]
            """);

        List<ParkingSpaceResponse> response = client.getFloorSpaces(1, 
            2, 
            ADMIN_KEY
        );

        assertAdminRequest("GET", "/lots/1/floors/2/spaces");
        assertEquals(List.of(
            new ParkingSpaceResponse(16, 2, 1, ParkingSpaceState.OCCUPIED),
            new ParkingSpaceResponse(17, 2, 2, ParkingSpaceState.AVAILABLE)
        ), response);
    }

    @Test
    void getFloorSpaces_returnsEmptyList_whenFloorHasNoSpaces() throws Exception {
        stubResponse(200, "[]");

        List<ParkingSpaceResponse> response = client.getFloorSpaces(1, 2, ADMIN_KEY);

        assertAdminRequest("GET", "/lots/1/floors/2/spaces");
        assertEquals(List.of(), response);
    }

    @Test
    void getFloorSpaces_throwsException_whenFloorNotFound() {
        stubResponse(404, """
            {"error_code":"PARKING_FLOOR_NOT_FOUND","msg":"Parking floor is not found."}
            """);

        ParkingApiException exception = assertThrows(
            ParkingApiException.class, () -> client.getFloorSpaces(
                1, 
                999, 
                ADMIN_KEY
            )
        );

        assertAdminRequest("GET", "/lots/1/floors/999/spaces");
        assertApiError(exception, 404, "PARKING_FLOOR_NOT_FOUND", "Parking floor is not found.");
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "<html>Bad gateway</html>",
        "",
        "null",
        "{}",
        "{\"error_code\":\" \" ,\"msg\":\"Bad gateway\"}",
        "{\"error_code\":\"BAD_GATEWAY\",\"msg\":\" \"}"
    })
    void errorResponse_usesFallback_whenBodyIsInvalid(String body) {
        stubResponse(502, body);

        ParkingApiException exception = assertThrows(
            ParkingApiException.class, () -> client.getSpaceSummary(1)
        );

        assertRequest("GET", SUMMARY_PATH, null);
        assertApiError(exception, 502, "UNEXPECTED_HTTP_RESPONSE", "Unexpected http response: 502");
    }

    @Test
    void getSpaceSummary_throwsException_whenRequestTimesOut() {
        // Do not send response headers until the request has timed out.
        // A latch allows teardown to release the handler without a fixed sleep.
        server.createContext("/", exchange -> {
            try {
                captureRequest(exchange);
                releaseResponse.await(15, TimeUnit.SECONDS);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            } finally {
                exchange.close();
            }
        });
        server.start();

        assertThrows(HttpTimeoutException.class, () -> client.getSpaceSummary(1));

        assertRequest("GET", SUMMARY_PATH, null);
    }

    @Test
    void verifyAdminKey_succeeds_whenKeyIsValid() throws Exception {
        stubResponse(204, "");

        client.verifyAdminKey(ADMIN_KEY);

        ReceivedRequest request = assertAdminRequest(
            "GET",
            ADMIN_AUTH_PATH
        );

        assertEquals("", request.body());
    }

    @Test
    void verifyAdminKey_throwsException_whenKeyIsInvalid() {
        stubResponse(401, """
            {
                "error_code": "ADMIN_KEY_INVALID",
                "msg": "Invalid or missing admin key."
            }
            """);

        ParkingApiException exception = assertThrows(
            ParkingApiException.class,
            () -> client.verifyAdminKey("invalid-key")
        );

        ReceivedRequest request = assertRequest(
            "GET",
            ADMIN_AUTH_PATH,
            null
        );

        assertEquals(
            "Bearer invalid-key",
            request.authorization()
        );

        assertApiError(
            exception,
            401,
            "ADMIN_KEY_INVALID",
            "Invalid or missing admin key."
        );
    }

    @Test
    void updatePlateNumber_returnsUpdatedSession() throws Exception {
        String updatedPlate = "456나7890";

        stubResponse(200, """
            {
                "session_id": 130,
                "plate_number": "456나7890",
                "entry_time": "2026-11-05T10:00:00Z",
                "exit_time": null,
                "parking_fee_krw": null,
                "floor_number": 2,
                "space_number": 3
            }
            """);

        ParkingSessionResponse response = client.updatePlateNumber(
            1,
            130L,
            new UpdateLicensePlateRequest(updatedPlate),
            ADMIN_KEY
        );

        ReceivedRequest request = assertAdminRequest(
            "PATCH",
            SESSIONS_PATH + "/130"
        );

        assertEquals("application/json", request.contentType());

        Map<String, String> body = mapper.readValue(
            request.body(),
            new TypeReference<Map<String, String>>() {}
        );

        assertEquals(
            Map.of("plate_number", updatedPlate),
            body
        );

        assertEquals(
            new ParkingSessionResponse(
                130L,
                updatedPlate,
                ENTRY_TIME,
                null,
                null,
                2,
                3
            ),
            response
        );
    }

    @Test
    void updatePlateNumber_throwsException_whenPlateIsInvalid() {
        stubResponse(400, """
            {
                "error_code": "PLATE_NUMBER_INVALID",
                "msg": "Invalid plate number"
            }
            """);

        ParkingApiException exception = assertThrows(
            ParkingApiException.class,
            () -> client.updatePlateNumber(
                1,
                130L,
                new UpdateLicensePlateRequest("ABC123"),
                ADMIN_KEY
            )
        );

        assertAdminRequest(
            "PATCH",
            SESSIONS_PATH + "/130"
        );

        assertApiError(
            exception,
            400,
            "PLATE_NUMBER_INVALID",
            "Invalid plate number"
        );
    }

    @Test
    void reassignParkingSpace_returnsNewAssignedSpace()
        throws Exception {

        stubResponse(200, """
            {
                "space_id": 17,
                "floor_number": 2,
                "space_number": 2,
                "current_state": "OCCUPIED"
            }
            """);

        ParkingSpaceResponse response = client.reassignParkingSpace(
            1,
            130L,
            ADMIN_KEY
        );

        ReceivedRequest request = assertAdminRequest(
            "POST",
            SESSIONS_PATH + "/130/reallocate"
        );

        assertEquals("", request.body());

        assertEquals(
            new ParkingSpaceResponse(
                17,
                2,
                2,
                ParkingSpaceState.OCCUPIED
            ),
            response
        );
    }

    @Test
    void reassignParkingSpace_throwsException_whenLotIsFull() {
        stubResponse(409, """
            {
                "error_code": "PARKING_LOT_FULL",
                "msg": "Parking lot is full."
            }
            """);

        ParkingApiException exception = assertThrows(
            ParkingApiException.class,
            () -> client.reassignParkingSpace(
                1,
                130L,
                ADMIN_KEY
            )
        );

        assertAdminRequest(
            "POST",
            SESSIONS_PATH + "/130/reallocate"
        );

        assertApiError(
            exception,
            409,
            "PARKING_LOT_FULL",
            "Parking lot is full."
        );
    }

    @Test
    void deleteParkingSession_succeeds() throws Exception {
        stubResponse(204, "");

        client.deleteParkingSession(
            1,
            130L,
            ADMIN_KEY
        );

        ReceivedRequest request = assertAdminRequest(
            "DELETE",
            SESSIONS_PATH + "/130"
        );

        assertEquals("", request.body());
    }

    @Test
    void deleteParkingSession_throwsException_whenSessionNotFound() {
        stubResponse(404, """
            {
                "error_code": "PARKING_SESSION_NOT_FOUND",
                "msg": "Parking session not found."
            }
            """);

        ParkingApiException exception = assertThrows(
            ParkingApiException.class,
            () -> client.deleteParkingSession(
                1,
                999L,
                ADMIN_KEY
            )
        );

        assertAdminRequest(
            "DELETE",
            SESSIONS_PATH + "/999"
        );

        assertApiError(
            exception,
            404,
            "PARKING_SESSION_NOT_FOUND",
            "Parking session not found."
        );
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "floorSummaries",
        "floorSpaces",
        "updatePlate",
        "reallocate",
        "delete"
    })
    void protectedOperations_throwsException_whenUnauthorized(
        String operation
    ) {
        stubResponse(401, """
            {
                "error_code": "ADMIN_KEY_INVALID",
                "msg": "Invalid or missing admin key."
            }
            """);

        ParkingApiException exception = assertThrows(
            ParkingApiException.class,
            () -> {
                switch (operation) {
                    case "floorSummaries" ->
                        client.getFloorSummaries(1, ADMIN_KEY);

                    case "floorSpaces" ->
                        client.getFloorSpaces(1, 2, ADMIN_KEY);

                    case "updatePlate" ->
                        client.updatePlateNumber(
                            1,
                            130L,
                            new UpdateLicensePlateRequest(PLATE_NUMBER),
                            ADMIN_KEY
                        );

                    case "reallocate" ->
                        client.reassignParkingSpace(
                            1,
                            130L,
                            ADMIN_KEY
                        );

                    case "delete" ->
                        client.deleteParkingSession(
                            1,
                            130L,
                            ADMIN_KEY
                        );

                    default ->
                        throw new IllegalArgumentException(
                            "Unknown operation: " + operation
                        );
                }
            }
        );

        assertNotNull(receivedRequest.get());

        assertEquals(
            "Bearer " + ADMIN_KEY,
            receivedRequest.get().authorization()
        );

        assertApiError(
            exception,
            401,
            "ADMIN_KEY_INVALID",
            "Invalid or missing admin key."
        );
    }
}
