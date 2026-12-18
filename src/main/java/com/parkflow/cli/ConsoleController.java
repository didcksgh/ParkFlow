package com.parkflow.cli;

import java.io.IOException;
import java.io.PrintStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Scanner;

import com.parkflow.api.client.ParkingApiClient;
import com.parkflow.api.dto.ParkingSessionResponse;
import com.parkflow.api.dto.SpaceSummaryResponse;
import com.parkflow.api.dto.VehicleEntryRequest;
import com.parkflow.api.dto.VehicleEntryResponse;
import com.parkflow.api.dto.VehicleExitRequest;
import com.parkflow.api.dto.VehicleExitResponse;
import com.parkflow.api.exception.ParkingApiException;

import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.json.JsonMapper;

public class ConsoleController {
    private final ParkingApiClient apiClient;
    private final int lotId;
    private final Scanner scanner;
    private final PrintStream out;

    public ConsoleController(ParkingApiClient apiClient, int lotId, Scanner scanner, PrintStream out) {
        this.apiClient = apiClient;
        this.lotId = lotId;
        this.scanner = scanner;
        this.out = out;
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

        ConsoleController controller = new ConsoleController(
            new ParkingApiClient(httpClient, mapper, baseUri), 1, new Scanner(System.in), System.out);
        controller.run();
               
    }

    public void run() {
        boolean isRun = true;

        while(isRun) {
            printMenu();
            try {
                String option = scanner.nextLine();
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
                    String plateNumber = scanner.nextLine();

                    VehicleEntryResponse response = apiClient.enterVehicle(lotId, new VehicleEntryRequest(plateNumber));
                     printEntryResponse(response);
                        
                    
                    break;
                }

                case "3": {
                    out.println("Selected: Exit Vehicle");

                    out.print("Enter Plate Number: ");
                    String plateNumber = scanner.nextLine();

                    
                    VehicleExitResponse response = apiClient.exitVehicle(lotId, new VehicleExitRequest(plateNumber));
                    printExitResponse(response);
                        
                    break;
                }
                case "4":{
                    out.println("Selected: Search Parking Session");

                    out.print("Enter Session ID: ");
                    String input = scanner.nextLine();
                    
                    long sessionId = Long.parseLong(input);
                    ParkingSessionResponse response = apiClient.getParkingSession(lotId, sessionId);
                    printParkingSessionResponse(response);
                
                    break;
                
                }
                case "5": {
                    out.println("Selected: View Vehicle Parking History");

                    out.print("Enter Plate Number: ");
                    String plateNumber = scanner.nextLine();

                    List<ParkingSessionResponse> result = apiClient.getParkingHistory(lotId, plateNumber);
                    printParkingHistory(result);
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
                out.println("Status Code: " + e.getStatusCode());
                out.println("Error Code: " + e.getErrorCode());
                out.println("Message: " + e.getMessage());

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

    private String formatParkingLocation(int floorNumber, int spaceNumber) {
        return "B%d-%02d".formatted(floorNumber, spaceNumber);
    }

    private void printMenu() {
        out.println("========== ParkFlow ==========");
        out.println("1. View Available Parking Spaces");
        out.println("2. Enter Vehicle");
        out.println("3. Exit Vehicle");
        out.println("4. Search Parking Session");
        out.println("5. View Vehicle Parking History");
        out.println("0. Exit");
        out.println("==============================");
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
}