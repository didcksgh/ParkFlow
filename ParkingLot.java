import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class ParkingLot {
    private ParkingFloor[] lot;
    private int totalSpace;
    private Set<String> parkedCar;
    private Map<String, List<ParkingRecord>> records;

    public ParkingLot(int totalFloor) {
        lot = new ParkingFloor[totalFloor];
        this.totalSpace = 0;
        parkedCar = new HashSet<>();
        records = new HashMap<>();
    }

    public void setFloorSpace(int floor, int space) {
        //check if any car is in the building
        if(parkedCar.size() != 0) {
            throw new IllegalStateException("Error: The building is not empty");
        }
        int idx = floor - 1;
        //check the floor validity
        if(idx < 0 || idx >= lot.length) {
            throw new IllegalArgumentException("Error: Invalid floor number: " + floor);
        }
        //check the space validity
        if(space < 0) {
            throw new IllegalArgumentException("Error: Invalid space number: " + space);

        }

        if(lot[idx] == null) {
            lot[idx] = new ParkingFloor(floor, space);
        }else {
            totalSpace -= lot[idx].getSpace();
            lot[idx].setSpace(space);
        }  
        totalSpace += lot[idx].getSpace();
    }

    public int getTotalFloor() {
        return lot.length;
    }

    public int getTotalSpace() {
        return totalSpace;
    }

    public int getavailableSpace() {
        return totalSpace - parkedCar.size();
    }

    public int[] getFloorInfo(int idx) {
        return new int[]{lot[idx].getFloor(), lot[idx].getSpace()};
    }

    public void enter(Vehicle car) {
        String plateNumber = car.getPlateNumber();

        //check if the car previously left the parking lot
        //wihtout proper exit record
        if(records.get(plateNumber) != null && !records.get(plateNumber).isEmpty()) {
            if(records.get(plateNumber).getLast().getOut() == null) {
                throw new IllegalStateException("Error: This car left the parking lot abnormal way");
            }
        }
        //check if there's a empty space
        if(parkedCar.size() >= getTotalSpace()) {
            throw new IllegalStateException("Error: There's no available parking lot");
        }
        //check if there's a duplicate plate number
        if(!parkedCar.add(car.getPlateNumber())) {
            throw new IllegalStateException("Error: Same plate number detected!");
        }
        ParkingRecord record = new ParkingRecord(LocalDateTime.now());

        records.putIfAbsent(car.getPlateNumber(), new ArrayList<>());
        records.get(car.getPlateNumber()).add(record);
    }

    public boolean searchCar(String plateNumber) {
        return parkedCar.contains(plateNumber);
    }

    public void printParkedCarList() {
        System.out.println("Cars currently parked in the building: ");
        for(String number : parkedCar) {
            System.out.println(number);
        }
    }

    public void exit(Vehicle car) {
        //check if the car is in the parked car set
        if(!parkedCar.contains(car.getPlateNumber())) {
            throw new IllegalStateException("Error: The car is not detected");
        }

        //check if the car is in out record
        //For v1, there's not pre-paid system
        //the last out should be null for a valid parking car
        if(records.get(car.getPlateNumber()).getLast().getOut() != null) {
            throw new IllegalStateException("Error: The car has no valid enter record");

        }
        //record the exit time
        records.get(car.getPlateNumber()).getLast().setOut(LocalDateTime.now());

        //remove the car from the parking car set
        parkedCar.remove(car.getPlateNumber());
    }
}
