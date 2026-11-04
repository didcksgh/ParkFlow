public class Main {
    public static void main(String[] args) {
        int floor = 1;
        int space = 10;

        //create the parking lot
        ParkingLot parkingLot = new ParkingLot(2);
        parkingLot.setFloorSpace(floor, space);
        

        parkingLot.setFloorSpace(2, 10);
        parkingLot.setFloorSpace(1, 15);
        

        for(int i = 0; i < parkingLot.getTotalFloor(); i++) {
            int[] floorInfo = parkingLot.getFloorInfo(i);
            System.out.println("The floor: " + floorInfo[0]);
            System.out.println("The space: " + floorInfo[1]);

        }

        System.out.println("The total space is " + parkingLot.getTotalSpace());

        
        /** 
        //car is created
        Vehicle car = new Vehicle("abc123");

        
        //car is entered
        parkingLot.enter(car);

        //retrieve the list of parked car
        parkingLot.printParkedCarList();

        //search the car in the parking lot
        String plateNumber1 = "abc123";
        System.out.println(parkingLot.searchCar(plateNumber1));
        String plateNumber2 = "123abc";
        System.out.println(parkingLot.searchCar(plateNumber2));

        Vehicle car2 = new Vehicle("123abc");
        
        parkingLot.enter(car2);

        parkingLot.printParkedCarList();

        System.out.println(parkingLot.searchCar(plateNumber2));
        **/
    }
    
}
