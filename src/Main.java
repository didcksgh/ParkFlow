package src;
public class Main {
    public static void main(String[] args) {
        int floor = 1;
        int space = 10;

        //create the parking lot
        ParkingLot parkingLot = new ParkingLot(1);
        parkingLot.setFloorSpace(floor, space);

        //car is created
        Vehicle car = new Vehicle("abc123");
        //car is entered
        parkingLot.enter(car);

        //retrieve the list of parked car
        parkingLot.printParkedCarList();

        //search the car in the parking lot
        String plateNumber1 = "abc123";
        System.out.println(parkingLot.searchCar(plateNumber1) ? "found " + plateNumber1 : "not found " + plateNumber1);
        System.out.println("The number of available lots is " + parkingLot.getavailableSpace());
        
        //car exit
        parkingLot.exit(car);

        parkingLot.printParkedCarList();
        System.out.println(parkingLot.searchCar(plateNumber1) ? "found " + plateNumber1 : "not found " + plateNumber1);

        System.out.println("The number of available lots is " + parkingLot.getavailableSpace());

        //car re-enter
        parkingLot.enter(car);
        parkingLot.printParkedCarList();
        System.out.println(parkingLot.searchCar(plateNumber1) ? "found " + plateNumber1 : "not found " + plateNumber1);

        System.out.println("The number of available lots is " + parkingLot.getavailableSpace());


        //car exit
        parkingLot.exit(car);

        parkingLot.printParkedCarList();
        System.out.println(parkingLot.searchCar(plateNumber1) ? "found " + plateNumber1 : "not found " + plateNumber1);

        System.out.println("The number of available lots is " + parkingLot.getavailableSpace());


    }
    
}
