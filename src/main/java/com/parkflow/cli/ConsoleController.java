package com.parkflow.cli;

import java.io.IOException;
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

    public ConsoleController(ParkingApiClient apiClient, int lotId) {
        this.apiClient = apiClient;
        this.lotId = lotId;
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
            new ParkingApiClient(httpClient, mapper, baseUri), 1);
        controller.run();
               
    }

    public void run() {
        Scanner sc = new Scanner(System.in);

        boolean isRun = true;

        while(isRun) {
            printMenu();
            try {
                String option = sc.nextLine();
                switch(option) {
                case "1":{
                    System.out.println("Selected: View Available Parking Space");
                   
                    SpaceSummaryResponse response = apiClient.getSpaceSummary(lotId);
                    printSpaceSummary(response);
                    
                    break;
                }
                case "2": {
                    System.out.println("Selected: Enter Vehicle");

                    System.out.print("Enter Plate Number: ");
                    String plateNumber = sc.nextLine();

                    VehicleEntryResponse response = apiClient.enterVehicle(lotId, new VehicleEntryRequest(plateNumber));
                     printEntryResponse(response);
                        
                    
                    break;
                }

                case "3": {
                    System.out.println("Selected: Exit Vehicle");

                    System.out.print("Enter Plate Number: ");
                    String plateNumber = sc.nextLine();

                    
                    VehicleExitResponse response = apiClient.exitVehicle(lotId, new VehicleExitRequest(plateNumber));
                    printExitResponse(response);
                        
                    break;
                }
                case "4":{
                    System.out.println("Selected: Search Parking Session");

                    System.out.print("Enter Session ID: ");
                    String input = sc.nextLine();
                    
                    long sessionId = Long.parseLong(input);
                    ParkingSessionResponse response = apiClient.getParkingSession(lotId, sessionId);
                    printParkingSessionResponse(response);
                
                    break;
                
                }
                case "5": {
                    System.out.println("Selected: View Vehicle Parking History");

                    System.out.print("Enter Plate Number: ");
                    String plateNumber = sc.nextLine();

                    List<ParkingSessionResponse> result = apiClient.getParkingHistory(lotId, plateNumber);
                    printParkingHistory(result);
                    break;
                }
                case "0":
                    System.out.println("Exiting ParkFlow...");
                    isRun = false;
                    break;
                
                default:
                    System.out.println("Please, select the valid option");
                    break;

                }

            } catch(NoSuchElementException e) {
                System.out.println("Input closed. Exiting ParkFlow...");
                return;

            } catch (NumberFormatException e) {
                        System.out.println("Invalid Session ID. Please Enter a valid number.");

            } catch(ParkingApiException e) {
                        System.out.println("Status Code: " + e.getStatusCode());
                        System.out.println("Error Code: " + e.getErrorCode());
                        System.out.println("Message: " + e.getMessage());

            } catch(IOException e) {
                        System.out.println("Failed to communicate with the server.");
                        System.out.println("Details: " + e.getMessage());

            } catch(InterruptedException e) {
                        Thread.currentThread().interrupt();
                        System.out.println("Request interrupted.");
                        return;
            }
        }
        
    }

    private void printMenu() {
        System.out.println("========== ParkFlow ==========");
        System.out.println("1. View Available Parking Spaces");
        System.out.println("2. Enter Vehicle");
        System.out.println("3. Exit Vehicle");
        System.out.println("4. Search Parking Session");
        System.out.println("5. View Vehicle Parking History");
        System.out.println("0. Exit");
        System.out.println("==============================");
        System.out.println("Select an option:");
    }

    private void printSpaceSummary(SpaceSummaryResponse res) {
        System.out.println("========== Parking Space Summary ==========");
        System.out.println("Total Spaces: " + res.totalSpaceCount());
        System.out.println("Occupied Space: " + res.occupiedSpaceCount());
        System.out.println("Available Space: " + res.availableSpaceCount());
        System.out.println("===========================================");
    }

    private void printEntryResponse(VehicleEntryResponse res) {
        System.out.println("Vehicle entered successfully.");
        System.out.println("Lot ID: " + res.lotId());
        System.out.println("Session ID: " + res.sessionId());
    }

    private void printExitResponse(VehicleExitResponse res) {
        System.out.println("Vehicle exited successfully.");
        System.out.println("Time: " + res.parkingDurationMin() + " minutes");
        System.out.println("Due: " + res.parkingFeeKrw() + " KRW");

    }

    private void printParkingSessionResponse(ParkingSessionResponse res) {
        System.out.println("========== Parking Session ==========");
        System.out.println("Session ID: " + res.sessionId());
        System.out.println("Plate Number: " + res.plateNumber());
        System.out.println("Entry Time: " + res.entryTime());
        if(res.exitTime() != null) {
            System.out.println("Exit Time: " + res.exitTime());
        }else {
            System.out.println("Exit Time: Not exited yet");
        }
        if(res.parkingFeeKrw() != null) {
            System.out.println("Parking Fee: " + res.parkingFeeKrw() + " KRW");
        }else {
            System.out.println("Parking Fee: Not calculated yet");
        }
        System.out.println("=====================================");
        
    }

    private void printParkingHistory(List<ParkingSessionResponse> res) {
        System.out.println("========== Parking History ==========");

        if(res.isEmpty()) {
            System.out.println("No parking history found.");
        }else{
            for(ParkingSessionResponse r : res) {
                printParkingSessionResponse(r);
            }
        }
        System.out.println("=====================================");

    }
    
}
