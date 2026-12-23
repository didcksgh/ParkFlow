package com.parkflow.validation;

public class LicensePlateRules {

    //Private use vehicles
    public static final String PRIVATE_VEHICLE = 
        "가나다라마거너더러머버서어저" +
        "고노도로모보소오조" +
        "구누두루무부수우주";

    //Commercial use vehicle
    public static final String COMMERCIAL_VEHICLE = 
        "바사아자배";
    
    
    //Rental Vehicles
    public static final String RENTAL_VEHICLE =
        "허하호";

    //Korean standard plate format
    public static final String PLATE_REGEX = 
        "^[0-9]{2,3}[" +
        PRIVATE_VEHICLE +
        COMMERCIAL_VEHICLE +
        RENTAL_VEHICLE +
        "][0-9]{4}$";

    //prevent instantiation
    private LicensePlateRules() {}

    public static boolean isValid(String plateNumber) {
        return plateNumber != null 
            && plateNumber.matches(PLATE_REGEX);
    }
}
