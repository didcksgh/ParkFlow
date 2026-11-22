package com.parkflow.api.client;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import com.parkflow.api.dto.ErrorResponse;
import com.parkflow.api.dto.SpaceSummaryResponse;
import com.parkflow.api.exception.ParkingApiException;

import tools.jackson.databind.json.JsonMapper;

public class ParkingApiClient {
    private final HttpClient httpClient;
    private final JsonMapper jsonMapper;
    private final URI baseUri;

    public ParkingApiClient(HttpClient httpClient, JsonMapper jsonMapper, URI baseUri) {
        this.httpClient = httpClient;
        this.jsonMapper = jsonMapper;
        this.baseUri = baseUri;
    }

    public SpaceSummaryResponse getSpaceSummary(long lotId) 
        throws ParkingApiException, IOException, InterruptedException{

        HttpRequest request = HttpRequest.newBuilder()
            .uri(baseUri.resolve("/lots/" + lotId + "/space/summary"))
            .header("Content-Type", "application/json")
            .header("x-mock-response-name", "SpaceSummary_404_LotNotFound")
            .GET()
            .build();

        HttpResponse<String> response = httpClient.send(
                request,
                HttpResponse.BodyHandlers.ofString()   
        );

        int status = response.statusCode();

        if(status == 200) {
            return jsonMapper.readValue(
                response.body(),
                SpaceSummaryResponse.class
            );

        }

        //expected error
        if(status == 400 || status == 404 || status == 409) {
            ErrorResponse err = jsonMapper.readValue(
                response.body(), 
                ErrorResponse.class
            );

            throw new ParkingApiException(
                status,
                err.errorCode(),
                err.msg()
            );
        }

        //unexpected error
        throw new ParkingApiException(
            status,
            "UNEXPECTED_HTTP_RESPONSE",
            "Unexoected http response: " + status
        );
    }
    
}
