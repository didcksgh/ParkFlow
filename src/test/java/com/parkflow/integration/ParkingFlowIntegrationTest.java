package com.parkflow.integration;

import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.jayway.jsonpath.JsonPath;

@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(
    classMode =  DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD
)
class ParkingFlowIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void getSpaceSummary_returnsInitialState() throws Exception{
        mockMvc.perform(
            get("/lots/1/space/summary")
        )
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.total_space_count").value(45))
        .andExpect(jsonPath("$.occupied_space_count").value(0))
        .andExpect(jsonPath("$.available_space_count").value(45));
    }

    @Test
    void parkingWorkFlow_entryAndExit_updatesSpaceCount() throws Exception{
        //Vehicle enter
        mockMvc.perform(
            post("/lots/1/parking_sessions")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"plate_number\" :\"123가4567\"}")
        )
        .andExpect(status().isCreated());
        
        //Search the sapce after the vehicle parked
        mockMvc.perform(
            get("/lots/1/space/summary")
        )
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.occupied_space_count").value(1))
        .andExpect(jsonPath("$.available_space_count").value(44));

        //Vehicle exit
        mockMvc.perform(
            post("/lots/1/parking_sessions/exit")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"plate_number\" :\"123가4567\"}")
        )
        .andExpect(status().isOk());

        //Search the space after the vehicle exit
        mockMvc.perform(
            get("/lots/1/space/summary")
        )
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.occupied_space_count").value(0))
        .andExpect(jsonPath("$.available_space_count").value(45));
    }

    @Test
    void parkingWorkFlow_entryAndExit_updatesParkingSession() throws Exception{
        //Vehicle enter
        MvcResult result = mockMvc.perform(
            post("/lots/1/parking_sessions")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"plate_number\" :\"123가4567\"}")
        )
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.session_id").isNumber())
        .andReturn();

        String responseBody = result.getResponse().getContentAsString();

        Number extractedId = JsonPath.read(responseBody, "$.session_id");
        long sessionId = extractedId.longValue();

        //search the parking session with session id
        mockMvc.perform(
            get("/lots/1/parking_sessions/" + sessionId)
        )
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.plate_number").value("123가4567"))
        .andExpect(jsonPath("$.entry_time").isNotEmpty())
        .andExpect(jsonPath("$.exit_time").isEmpty());

        //vehicle exit
        mockMvc.perform(
            post("/lots/1/parking_sessions/exit")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"plate_number\" :\"123가4567\"}")
        )
        .andExpect(status().isOk());

        //search the session after exit
        mockMvc.perform(
            get("/lots/1/parking_sessions/" + sessionId)
        )
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.plate_number").value("123가4567"))
        .andExpect(jsonPath("$.entry_time").isNotEmpty())
        .andExpect(jsonPath("$.exit_time").isNotEmpty())
        .andExpect(jsonPath("$.parking_fee_krw").isNotEmpty());

        //check if the session is updated in the history
        mockMvc.perform(
            get("/lots/1/parking_sessions")
            .queryParam("plate_number", "123가4567")
        )
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(1))
        .andExpect(jsonPath("$[0].plate_number").value("123가4567"))
        .andExpect(jsonPath("$[0].session_id").value(is(sessionId), Long.class));
    }

    @Test
    void duplicatedEntry_doesNotModifyParkingState() throws Exception {
        mockMvc.perform(
            post("/lots/1/parking_sessions")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"plate_number\" :\"123가4567\"}")
        )
        .andExpect(status().isCreated());

        //second entry attmpet(should be failed)
        mockMvc.perform(
            post("/lots/1/parking_sessions")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"plate_number\" :\"123가4567\"}")
        )
        .andExpect(status().isConflict());

        //check the space count
        mockMvc.perform(
            get("/lots/1/space/summary")
        )
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.occupied_space_count").value(1))
        .andExpect(jsonPath("$.available_space_count").value(44));

        //check the session
        //only 1 sessoin should be created
        mockMvc.perform(
            get("/lots/1/parking_sessions")
            .queryParam("plate_number", "123가4567")
        )
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(1));

        //check if the vehicle can exit
        mockMvc.perform(
            post("/lots/1/parking_sessions/exit")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"plate_number\" :\"123가4567\"}")
        )
        .andExpect(status().isOk());

        //check the updated space summary
        mockMvc.perform(
            get("/lots/1/space/summary")
        )
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.occupied_space_count").value(0))
        .andExpect(jsonPath("$.available_space_count").value(45));
    }

    @Test
    void exitNotParkedVehicle_doesNotModifyParkingState() throws Exception{
        //Vehicle A entered
        MvcResult result = mockMvc.perform(
            post("/lots/1/parking_sessions")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"plate_number\" :\"123가4567\"}")
        )
        .andExpect(status().isCreated())
        .andReturn();

        String responseBody = result.getResponse().getContentAsString();
        Number extractedId = JsonPath.read(responseBody, "$.session_id");
        long sessionId = extractedId.longValue();

        //Unparked vehicle exit attept
        mockMvc.perform(
            post("/lots/1/parking_sessions/exit")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"plate_number\" :\"123가4568\"}")
        )
        .andExpect(status().isNotFound());

        //check the space summary
        mockMvc.perform(
            get("/lots/1/space/summary")
        )
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.occupied_space_count").value(1))
        .andExpect(jsonPath("$.available_space_count").value(44));

        //check if Vehicle A session is active
        mockMvc.perform(
            get("/lots/1/parking_sessions/" + sessionId)
        )
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.plate_number").value("123가4567"))
        .andExpect(jsonPath("$.entry_time").isNotEmpty())
        .andExpect(jsonPath("$.exit_time").isEmpty());

        //Vehicle A exited
        mockMvc.perform(
            post("/lots/1/parking_sessions/exit")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"plate_number\" :\"123가4567\"}")
        )
        .andExpect(status().isOk());

        //check the space summary
        mockMvc.perform(
            get("/lots/1/space/summary")
        )
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.occupied_space_count").value(0))
        .andExpect(jsonPath("$.available_space_count").value(45));

    }

    @Test
    void enterInvalidPlateNumber_doesNotModifyParkingState() throws Exception {
        //Invalid plate enter attempt
        mockMvc.perform(
            post("/lots/1/parking_sessions")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"plate_number\" :\"ABC123\"}")
        )
        .andExpect(status().isBadRequest());

        //check the space summary
        mockMvc.perform(
            get("/lots/1/space/summary")
        )
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.occupied_space_count").value(0))
        .andExpect(jsonPath("$.available_space_count").value(45));
    }
}