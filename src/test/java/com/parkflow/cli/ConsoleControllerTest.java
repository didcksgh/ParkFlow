package com.parkflow.cli;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Scanner;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.json.JsonMapper;

import com.parkflow.api.client.ParkingApiClient;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

class ConsoleControllerTest {
    private ParkingApiClient apiClient;
    private HttpServer server;

    @BeforeEach
    void setUp() throws Exception{
        server = HttpServer.create(
            new InetSocketAddress("127.0.0.1", 0), 0
        );
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3))
                .build();

        JsonMapper mapper = JsonMapper.builder()
                .propertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE)
                .build();
        URI baseUri = URI.create("http://127.0.0.1:" + server.getAddress().getPort());

        apiClient = new ParkingApiClient(httpClient, mapper, baseUri);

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

    private String testController(Scanner scanner) {
        ByteArrayOutputStream outputBuffer = new ByteArrayOutputStream();

        PrintStream out = new PrintStream(
            outputBuffer,
            true,
            StandardCharsets.UTF_8
        );

        ConsoleController controller = new ConsoleController(apiClient, 1, scanner, out);
        controller.run();

        return outputBuffer.toString(StandardCharsets.UTF_8);
    }
    
    @Test
    void getSpaceSummary_displaysExpectCounts() {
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
                sendJsonResponse(exchange, 200, json);
            }
        );

        server.start();

        Scanner scanner = new Scanner("1\n0\n");
        
        String output = testController(scanner);

        assertTrue(output.contains("Total Spaces: 45"));
        assertTrue(output.contains("Occupied Space: 10"));
        assertTrue(output.contains("Available Space: 35"));
        assertTrue(output.contains("Exiting ParkFlow..."));
    }

    @Test
    void enterVehicle_displayCreatedSession() {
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
                sendJsonResponse(exchange, 201, json);
            }
        );

        server.start();

        Scanner scanner = new Scanner("2\n123가4567\n0\n");
        
        String output = testController(scanner);

        assertTrue(output.contains("Enter Plate Number: "));
        assertTrue(output.contains("Vehicle entered successfully."));
        assertTrue(output.contains("Lot ID: 1"));
        assertTrue(output.contains("Session ID: 130"));
        assertTrue(output.contains("Exiting ParkFlow..."));
    }

    @Test
    void enterVehicle_whenAlreadyParked_displayErrorAndContinues() {
        String json = """
            {
                "error_code": "VEHICLE_ALREADY_PARKED",
                "msg": "This vehicle is already parked."
            }
        """;

        server.createContext(
            "/lots/1/parking_sessions",
            exchange ->
            {
                sendJsonResponse(exchange, 409, json);
            }
        );

        server.start();

        Scanner scanner = new Scanner("2\n123가4567\n0\n");

        String output = testController(scanner);

        assertTrue(output.contains("Status Code: 409"));
        assertTrue(output.contains("Error Code: VEHICLE_ALREADY_PARKED"));
        assertTrue(output.contains("Message: This vehicle is already parked."));
        assertTrue(output.contains("Exiting ParkFlow..."));
    }

    @Test
    void enterVehicle_whenInputClosed_exitsGracefully() {
        Scanner scanner = new Scanner("2\n");

        String output = testController(scanner);

        assertTrue(output.contains("Input closed. Exiting ParkFlow..."));
        assertFalse(output.contains("Vehicle entered successfully."));
    }

    @Test
    void exitVehicle_displaysParkingDurationAndFee() {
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
                sendJsonResponse(exchange, 200, json);
            }
        );

        server.start();

        Scanner scanner = new Scanner("3\n123가4567\n0\n");

        String output = testController(scanner);

        assertTrue(output.contains("Enter Plate Number: "));
        assertTrue(output.contains("Vehicle exited successfully."));
        assertTrue(output.contains("Time: 95 minutes"));
        assertTrue(output.contains("Due: 7000 KRW"));
        assertTrue(output.contains("Exiting ParkFlow..."));
    }

    @Test
    void exitVehicle_whenInvalidPlateNumber_displayErrorAndContinue() {
        String json = """
        {
            "error_code": "PLATE_NUMBER_INVALID",
            "msg": "Invalid plate number"

        }""";

        server.createContext(
            "/lots/1/parking_sessions/exit",
            exchange -> 
            {
                sendJsonResponse(exchange, 400, json);
            }
        );

        server.start();

        Scanner scanner = new Scanner("3\nABC123\n0\n");

        String output = testController(scanner);

        assertTrue(output.contains("Status Code: 400"));
        assertTrue(output.contains("Error Code: PLATE_NUMBER_INVALID"));
        assertTrue(output.contains("Message: Invalid plate number"));
        assertTrue(output.contains("Exiting ParkFlow..."));

    }

    @Test
    void getParkingSession_displaysActiveSession() {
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
                sendJsonResponse(exchange, 200, json);
            }
        );

        server.start();

        Scanner scanner = new Scanner("4\n130\n0\n");

        String output = testController(scanner);

        assertTrue(output.contains("Session ID: 130"));
        assertTrue(output.contains("Plate Number: 123가4567"));
        assertTrue(output.contains("Entry Time: 2026-11-05T10:00:00Z"));
        assertTrue(output.contains("Exit Time: Not exited yet"));
        assertTrue(output.contains("Parking Fee: Not calculated yet")); 
        assertTrue(output.contains("Exiting ParkFlow..."));
    }

    @Test
    void getParkingSession_whenInvalidSessionId_displaysErrorAndContinue() {
        Scanner scanner = new Scanner("4\nabc\n0\n");
        String output = testController(scanner);

        assertTrue(output.contains("Invalid Session ID. Please Enter a valid number."));
        assertTrue(output.contains("Exiting ParkFlow..."));
    }

    @Test
    void getParkingHistory_displaysHistory() {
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
            "/lots/1/parking_sessions" ,
            exchange -> 
            {
                sendJsonResponse(exchange, 200, json);
            }
        );

        server.start();

        Scanner scanner = new Scanner("5\n123가4567\n0\n");

        String output = testController(scanner);
        
        assertTrue(output.contains("Session ID: 130"));
        assertTrue(output.contains("Session ID: 145"));
        assertTrue(
            output.indexOf("Session ID: 130")
            < output.indexOf("Session ID: 145")
        );
    }
}
