package com.parkflow.cli;

import java.io.Console;
import java.io.IOException;
import java.io.PrintStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Scanner;

import com.parkflow.api.client.ParkingApiClient;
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

import tools.jackson.core.JacksonException;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.json.JsonMapper;

public class ConsoleController {
    private final ParkingApiClient apiClient;
    private final int lotId;
    private final Scanner scanner;
    private final Console console;
    private final PrintStream out;

    public ConsoleController(
    ParkingApiClient apiClient,
    int lotId,
    Scanner scanner,
    PrintStream out
    ) {
        this.apiClient = apiClient;
        this.lotId = lotId;
        this.scanner = scanner;
        this.out = out;
        console = null;
        
    }

    private ConsoleController(
        ParkingApiClient apiClient,
        int lotId,
        Scanner scanner,
        PrintStream out,
        Console console
    ) {
        this.apiClient = apiClient;
        this.lotId = lotId;
        this.scanner = scanner;
        this.out = out;
        this.console = console;
    }
    public static void main(String[] args) {
        HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(3))
            .build();
        
        JsonMapper mapper = JsonMapper.builder()
            .propertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE)
            .build();

        String baseUrl = args.length > 0 ? args[0] : "http://localhost:8080";

        URI baseUri = URI.create(baseUrl);
        Console console = System.console();

        ConsoleController controller = new ConsoleController(
            new ParkingApiClient(httpClient, mapper, baseUri), 
            1, 
            console == null ? new Scanner(System.in) : null,
            System.out,
            console
        );
        controller.run();
               
    }

    private String readLine() {
        if(console == null) {
            return scanner.nextLine();
        }

        String input = console.readLine();

        if(input == null) {
            throw new NoSuchElementException(
                "Input closed."
            );
        }

        return input;
    }

    private String readAdminKey() {
        if(console == null) {
            out.println(
                "WARNING: Admin key input cannot be hidden."
            );
        }

        out.print("Enter Admin Key: ");
        out.flush();

        if(console == null) {
            return readLine();
        }

        char[] password = console.readPassword();

        if(password == null) {
            throw new NoSuchElementException(
                "input closed."
            );
        }

        try{
            return new String(password);
        } finally {
            Arrays.fill(password, '\0');
        }
    }

    public void run() {
        boolean isRun = true;

        while(isRun) {
            printMenu();
            try {
                String option = readLine();
                switch(option) {
                case "1":{
                    out.println("Selected: View Available Parking Space");
                   
                    SpaceSummaryResponse response = apiClient.getSpaceSummary(lotId);
                    printSpaceSummary(response);
                    
                    break;
                }
                case "2": {
                    out.println("Selected: Enter Vehicle");

                    out.print("Enter Plate Number: ");
                    String plateNumber = readLine();

                    VehicleEntryResponse response = apiClient.enterVehicle(lotId, new VehicleEntryRequest(plateNumber));
                     printEntryResponse(response);
                        
                    
                    break;
                }

                case "3": {
                    out.println("Selected: Exit Vehicle");

                    out.print("Enter Plate Number: ");
                    String plateNumber = readLine();

                    
                    VehicleExitResponse response = apiClient.exitVehicle(lotId, new VehicleExitRequest(plateNumber));
                    printExitResponse(response);
                        
                    break;
                }
                case "4":{
                    out.println("Selected: Search Parking Session");

                    out.print("Enter Session ID: ");
                    String input = readLine();
                    
                    long sessionId = Long.parseLong(input);
                    ParkingSessionResponse response = apiClient.getParkingSession(lotId, sessionId);
                    printParkingSessionResponse(response);
                
                    break;
                
                }
                case "5": {
                    out.println("Selected: View Vehicle Parking History");

                    out.print("Enter Plate Number: ");
                    String plateNumber = readLine();

                    List<ParkingSessionResponse> result = apiClient.getParkingHistory(lotId, plateNumber);
                    printParkingHistory(result);
                    break;
                }
                case "6": {
                    enterAdminMenu();
                    break;
                }
                case "0":
                    out.println("Exiting ParkFlow...");
                    isRun = false;
                    break;
                
                default:
                    out.println("Please, select the valid option");
                    break;

                }

            } catch(NoSuchElementException e) {
                out.println("Input closed. Exiting ParkFlow...");
                return;

            } catch (NumberFormatException e) {
                out.println("Invalid Session ID. Please Enter a valid number.");

            } catch(ParkingApiException e) {
                printApiError(e);

            } catch (JacksonException e) {
                out.println("Failed to process JSON data.");
                out.println("Check the current state before retrying.");
            } catch(IOException e) {
                out.println("Failed to communicate with the server.");
                out.println("Details: " + e.getMessage());

            } catch(InterruptedException e) {
                Thread.currentThread().interrupt();
                out.println("Request interrupted.");
                return;
            }
        }
        
    }

    private void enterAdminMenu() 
        throws ParkingApiException, IOException, InterruptedException {
        
        out.print("Enter Admin Key: ");
        String adminKey = readAdminKey();

        if(adminKey.isBlank()) {
            out.println("Admin key must not be blank.");
            return;
        }
        try {
            apiClient.verifyAdminKey(adminKey);
        } catch(IllegalArgumentException e) {
            out.println("Invalid admin key or request format.");
            return;
        }

        out.println("Admin authentication successful.");

        runAdminMenu(adminKey);
    }

    private long readSessionId() {
        out.print("Enter Session ID: ");
        String input = readLine();

        long sessionId = Long.parseLong(input);

        if (sessionId <= 0) {
            throw new NumberFormatException(
                "Session ID must be positive."
            );
        }

        return sessionId;
    }

    private void runAdminMenu(String adminKey) 
        throws InterruptedException
    {
        while(true) {
            printAdminMenu();
            try{
                String option = readLine();

                switch(option) {
                    case "1": {
                        out.println("Selected: Detailed availability");
                        viewDetailedAvailability(adminKey);
                        break;
                    }

                    case "2": {
                        out.println("Selected: Update License Plate");
                        updateLicensePlate(adminKey);
                        break;
                    }

                    case "3": {
                        out.println("Selected: Reallocate Parking Space");
                        reallocateParkingSpace(adminKey);
                        break;
                    }

                    case "4": {
                        out.println("Selected: Delete Parking Session");
                        deleteParkingSession(adminKey);
                        break;
                    }

                    case "0": {
                        out.println("Admin session ended.");
                        return;
                    }

                    default: {
                        out.println("Please, select the valid option");
                        break;
                    }
                }
            }catch (NumberFormatException e) {
                out.println(
                    "Invalid Session ID. Please Enter a valid number."
                );

            } catch (ParkingApiException e) {
                printApiError(e);

                if (e.getStatusCode() == 401) {
                    out.println("Admin authentication failed.");
                    out.println("Admin session ended.");
                    return;
                }

            }catch (JacksonException e) {
                out.println("Failed to process JSON data.");
                out.println("Check the current state before retrying.");
            } catch (IOException e) {
                out.println("Failed to communicate with the server.");
                out.println(
                    "Check the current state before retrying."
                );
            }
        }
    }

    private void viewDetailedAvailability(String adminKey) 
        throws ParkingApiException, IOException, InterruptedException{
        
        while(true) {
            SpaceSummaryResponse lotSummary = apiClient.getSpaceSummary(lotId);

            List<FloorSummaryResponse> floorSummaries = 
                apiClient.getFloorSummaries(lotId, adminKey);
            
            printSpaceSummary(lotSummary);
            printFloorSummaries(floorSummaries);

            out.println("Enter Floor Number: " );
            out.println("0. Return to Admin Menu");

            String input = readLine();

            int floorNumber;

            try{
                floorNumber = Integer.parseInt(input);
            } catch(NumberFormatException e) {
                out.println("Invalid floor number.");
                continue;
            }

            if(floorNumber == 0) {
                return;
            }

            boolean floorExists = floorSummaries.stream()
                .anyMatch(floor -> floor.floorNumber() == floorNumber);
            
            if(!floorExists) {
                out.println("Please select a listed floor.");
                continue;
            }

            viewFloorSpaces(floorNumber, adminKey);
        }   
    }

    private void viewFloorSpaces(int floorNumber, String adminKey) 
        throws ParkingApiException, IOException, InterruptedException
    {
        while(true) {
            List<ParkingSpaceResponse> spaces = apiClient.getFloorSpaces(
                lotId, 
                floorNumber, 
                adminKey
            );

            printFloorSpaces(floorNumber, spaces);

            while(true) {
                out.println("1. Refresh Floor Availability");
                out.println("0. Return to Floor Selection");

                String option = readLine();

                if("0".equals(option)) {
                    return;
                }

                if("1".equals(option)) {
                    break;
                }

                out.println("Please, select the valid option");
            }
        }     
        
    }

    private void updateLicensePlate(String adminKey) 
        throws ParkingApiException, IOException, InterruptedException
    {
        
        long sessionId = readSessionId();

        out.print("Enter New Plate Number: ");
        String newPlateNumber = readLine();

        UpdateLicensePlateRequest request = 
            new UpdateLicensePlateRequest(newPlateNumber);

        ParkingSessionResponse response = apiClient.updatePlateNumber(
            lotId, 
            sessionId, 
            request, 
            adminKey
        );

        out.println("License plate updated successfully.");

        printParkingSessionResponse(response);
    }

    private void recoverReallocation(long sessionId) 
        throws InterruptedException{
        try {
            ParkingSessionResponse response = apiClient.getParkingSession(lotId, sessionId);
            out.println("Current session state: ");
            printParkingSessionResponse(response);
            out.println(
                "Session Status: "
                    + (response.exitTime() == null
                        ? "ACTIVE"
                        : "COMPLETED")
            );
        }catch(ParkingApiException e) {
            printApiError(e);

            if (isSessionNotFound(e)) {
                out.println("The targeted session was not found.");
            }

        } catch (JacksonException e) {
            out.println("Failed to read current session state.");

        } catch (IOException e) {
            out.println("Failed to retrieve current session state.");
        }

        out.println(
            "The original reallocation outcome could not be confirmed."
        );

        out.println(
            "No automatic reallocation retry was performed."
        );
    }

    private void reallocateParkingSpace(String adminKey)
        throws ParkingApiException, IOException, InterruptedException 
    {
        long sessionId = readSessionId();

        ParkingSpaceResponse response; 
        try {
            response = apiClient.reassignParkingSpace(
                lotId, 
                sessionId, 
                adminKey
            );

        }catch(IOException e) {
            out.println("Reallocation outcome is unknown.");
            out.println("Checking current session state...");

            recoverReallocation(sessionId);
            return;

        }
        out.println("Parking space reallocated successfully.");

        out.println(
            "New Assigned Parking Space: " 
            + formatParkingLocation(response.floorNumber(), response.spaceNumber())
        );
    }

    private boolean isSessionNotFound(ParkingApiException e) {
        return e.getStatusCode() == 404
            && "PARKING_SESSION_NOT_FOUND".equals(
                e.getErrorCode()
            );
    }

    private void printDeletionObjectiveSatisfied(long sessionId) {
        out.println(
            "Deletion objective satisfied. "
                + "The targeted session is absent."
        );

        out.println("Session ID: " + sessionId);
    }

    private void recoverDeletion(long sessionId, String adminKey)
        throws ParkingApiException, InterruptedException 
    {
        try{
            ParkingSessionResponse response = apiClient.getParkingSession(lotId, sessionId);

            if(response == null) {
                out.println("Invalid session response.");
                out.println("Deletion outcome could not be confirmed.");
                return;
            }
        }catch (ParkingApiException e) {
            if (isSessionNotFound(e)) {
                printDeletionObjectiveSatisfied(sessionId);
                return;
            }

            printApiError(e);

            out.println("Deletion outcome could not be confirmed.");
            return;

        }  catch (JacksonException e) {
            out.println("Failed to read current session state.");
            out.println("Deletion outcome could not be confirmed.");
            return;

        } catch (IOException e) {
            out.println("Failed to retrieve current session state.");
            out.println("Deletion outcome could not be confirmed.");
            return;
        }

        out.println("The targeted session still exists.");
        out.println("Retrying deletion once...");

        try {
            apiClient.deleteParkingSession(
                lotId,
                sessionId,
                adminKey
            );

            printDeletionObjectiveSatisfied(sessionId);

        } catch (ParkingApiException e) {

            if (isSessionNotFound(e)) {
                printDeletionObjectiveSatisfied(sessionId);
                return;
            }

            // Let runAdminMenu() handle definitive HTTP errors.
            throw e;

        } catch (IOException e) {
            out.println("Deletion retry failed.");
            out.println("Deletion outcome could not be confirmed.");
            out.println("No further retry will be performed.");
        }
    }

    private void deleteParkingSession(String adminKey) 
        throws ParkingApiException, IOException, InterruptedException
    {
        long sessionId = readSessionId();

        out.println(
            "WARNING: This operation permanently deletes "
            + "the parking session."
        );

        out.print("Type YES to confirm deletion: ");
        String input = readLine();

        if(!input.toUpperCase().equals("YES")) {
            out.println("Session deletion cancelled.");
            return;
        }

        try {
            apiClient.deleteParkingSession(
                lotId, 
                sessionId, 
                adminKey
            );
        } catch(IOException e) {
            out.println("Deletion outcome is unknown.");
            out.println("Checking current session state...");

            recoverDeletion(sessionId, adminKey);
            return;

        }

        out.println("Parking session deleted successfully.");
        out.println("Deleted Session ID: " + sessionId);
    }

    private String formatParkingLocation(int floorNumber, int spaceNumber) {
        return "B%d-%02d".formatted(floorNumber, spaceNumber);
    }

    private void printApiError(ParkingApiException e) {
        out.println("Status Code: " + e.getStatusCode());
        out.println("Error Code: " + e.getErrorCode());
        out.println("Message: " + e.getMessage());
    }

    private void printMenu() {
        out.println("========== ParkFlow ==========");
        out.println("1. View Available Parking Spaces");
        out.println("2. Enter Vehicle");
        out.println("3. Exit Vehicle");
        out.println("4. Search Parking Session");
        out.println("5. View Vehicle Parking History");
        out.println("6. Admin Menu");
        out.println("0. Exit");
        out.println("==============================");
        out.println("Select an option:");
    }

    private void printAdminMenu() {
        out.println("========== ParkFlow Admin ==========");
        out.println("1. View Detailed Parking Availability");
        out.println("2. Update License Plate");
        out.println("3. Reallocate Parking Space");
        out.println("4. Delete Parking Session");
        out.println("0. Return to Main Menu");
        out.println("===================================");
        out.println("Select an option:");
    }

    private void printSpaceSummary(SpaceSummaryResponse res) {
        out.println("========== Parking Space Summary ==========");
        out.println("Total Spaces: " + res.totalSpaceCount());
        out.println("Occupied Space: " + res.occupiedSpaceCount());
        out.println("Available Space: " + res.availableSpaceCount());
        out.println("===========================================");
    }

    private void printEntryResponse(VehicleEntryResponse res) {
        out.println("Vehicle entered successfully.");
        out.println("Lot ID: " + res.lotId());
        out.println("Session ID: " + res.sessionId());
        out.println("Assigned Parking Space: " + formatParkingLocation(res.floorNumber(), res.spaceNumber()));
    }

    private void printExitResponse(VehicleExitResponse res) {
        out.println("Vehicle exited successfully.");
        out.println("Time: " + res.parkingDurationMin() + " minutes");
        out.println("Due: " + res.parkingFeeKrw() + " KRW");

    }

    private void printParkingSessionResponse(ParkingSessionResponse res) {
        out.println("========== Parking Session ==========");
        out.println("Session ID: " + res.sessionId());
        out.println("Plate Number: " + res.plateNumber());
        out.println("Entry Time: " + res.entryTime());
        if(res.exitTime() != null) {
            out.println("Exit Time: " + res.exitTime());
        }else {
            out.println("Exit Time: Not exited yet");
        }
        if(res.parkingFeeKrw() != null) {
            out.println("Parking Fee: " + res.parkingFeeKrw() + " KRW");
        }else {
            out.println("Parking Fee: Not calculated yet");
        }
        out.println("Assigned Parking Space: " + formatParkingLocation(res.floorNumber(), res.spaceNumber()));
        out.println("=====================================");     
    }

    private void printParkingHistory(List<ParkingSessionResponse> res) {
        out.println("========== Parking History ==========");

        if(res.isEmpty()) {
            out.println("No parking history found.");
        }else{
            for(ParkingSessionResponse r : res) {
                printParkingSessionResponse(r);
            }
        }
        out.println("=====================================");
    }

    private void printFloorSummaries(List<FloorSummaryResponse> floorSummaries) {
        out.println("========== Floor Availability ==========");

        out.printf(
            "%-8s %8s %10s %10s%n",
            "Floor",
            "Total",
            "Occupied",
            "Available"
        );

        out.println("----------------------------------------");

        for(FloorSummaryResponse floor : floorSummaries) {
            SpaceSummaryResponse summary = floor.spaceSummary();

            out.printf(
                "%-8s %8d %10d %10d%n",
                "B" + floor.floorNumber(),
                summary.totalSpaceCount(),
                summary.occupiedSpaceCount(),
                summary.availableSpaceCount()
            );
        }

        if(floorSummaries.isEmpty()) {
            out.println("No parking floors found.");
        }

        out.println("----------------------------------------");
    }

    private void printFloorSpaces(
        int floorNumber, 
        List<ParkingSpaceResponse> spaces
    ) {
        long availableSpaceCount = spaces.stream()
            .filter(space ->
                space.currentState() == ParkingSpaceState.AVAILABLE   
            )
            .count();

        long occupiedSpaceCount = spaces.stream()
            .filter(space ->
                space.currentState() == ParkingSpaceState.OCCUPIED   
            )
            .count();

        out.println("========== B" + floorNumber
            + " Parking Spaces ==========");

        out.println("Total Spaces: " + spaces.size());
        out.println("Occupied Spaces: " + occupiedSpaceCount);
        out.println("Available Spaces: " + availableSpaceCount);

        out.println("----------------------------------------");

        spaces.stream()
            .sorted(
                Comparator.comparingInt(
                    ParkingSpaceResponse::spaceNumber
                )
            )
            .forEach(space -> {
                String location = formatParkingLocation(
                    space.floorNumber(),
                    space.spaceNumber()
                );

                String indicator =
                    space.currentState() == ParkingSpaceState.AVAILABLE
                        ? "O"
                        : "X";

                out.printf(
                    "%-10s [%s] %s%n",
                    location,
                    indicator,
                    space.currentState()
                );
            });

        if (spaces.isEmpty()) {
            out.println("No parking spaces found.");
        }

        out.println("----------------------------------------");
        out.println("O: Available | X: Occupied");
        out.println("========================================");
        }
}