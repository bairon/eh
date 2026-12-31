package com.eldritch.lobby;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Stage 5 full Spring Boot + H2 JPA + Security + WebSocket + REST API integration test.
 * Boots the complete application context and exercises the entire end-to-end lobby, bot,
 * save/load, game start, live state, and player answer lifecycle over HTTP.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:eh_stage5_test;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.show-sql=false",
        "eldritch.quiz.firestore.enabled=false",
        "server.port=0"
})
@AutoConfigureMockMvc
class Stage5SpringBootApiIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private EhLobbyManager lobbyManager;

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Test
    void fullSpringBootHttpLobbyBotSaveLoadAndGameplayLifecycle() throws Exception {
        // 1. Unauthenticated lobby calls return 401 (never 500 NPE)
        mockMvc.perform(post("/api/lobby/join")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"lobbyId\":\"nonexistent\"}"))
                .andExpect(status().isUnauthorized());

        // 2. Register & authenticate a user -> returns authenticated session
        MockHttpSession session = new MockHttpSession();
        String login = "hunter_" + System.nanoTime();
        String regBody = "{\"login\":\"" + login + "\",\"password\":\"secret123\"}";
        MvcResult regRes = mockMvc.perform(post("/api/auth/register")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(regBody))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode regJson = MAPPER.readTree(regRes.getResponse().getContentAsString());
        assertEquals(login, regJson.get("login").asText());

        // 3. Verify catalog & static data endpoints
        mockMvc.perform(get("/api/user").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.login").value(login));

        mockMvc.perform(get("/api/static/data").session(session))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/investigator/list").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(12));

        MvcResult ancientRes = mockMvc.perform(get("/api/ancient-one/list").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4))
                .andReturn();
        JsonNode ancientsJson = MAPPER.readTree(ancientRes.getResponse().getContentAsString());
        assertTrue(ancientsJson.get(1).has("cultistsProfile"), "AncientOne catalog must expose cultistsProfile");

        // 4. Create lobby, configure Ancient One, select investigator, add bot
        MvcResult createRes = mockMvc.perform(post("/api/lobby/create")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"gameName\":\"Arkham Night\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gameName").value("Arkham Night"))
                .andReturn();
        String lobbyId = MAPPER.readTree(createRes.getResponse().getContentAsString()).get("id").asText();
        assertNotNull(lobbyId);

        // Invalid Ancient One rejected with 400
        mockMvc.perform(post("/api/ancient-one/select")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":\"cthulhu_nonexistent\"}"))
                .andExpect(status().isBadRequest());

        // Valid Ancient One selected
        mockMvc.perform(post("/api/ancient-one/select")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":\"azathoth\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ancientId").value("azathoth"));

        // Invalid investigator rejected with 400
        mockMvc.perform(post("/api/investigator/select")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":\"unknown_inv\"}"))
                .andExpect(status().isBadRequest());

        // Valid investigator selected
        mockMvc.perform(post("/api/investigator/select")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":\"jim\"}"))
                .andExpect(status().isOk());

        // Add a bot partner ("mark") so the lobby has 2 ready seats
        MvcResult botRes = mockMvc.perform(post("/api/lobby/add-bot")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nickname\":\"Bot Mark\",\"investigatorId\":\"mark\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.agents.length()").value(2))
                .andReturn();
        assertEquals(2, MAPPER.readTree(botRes.getResponse().getContentAsString()).get("agents").size());

        // 5. Save lobby snapshot to H2 DB, list saves, and restore
        MvcResult saveRes = mockMvc.perform(post("/api/lobby/save").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.saveId").isNotEmpty())
                .andExpect(jsonPath("$.ancientOneId").value("azathoth"))
                .andReturn();
        String saveId = MAPPER.readTree(saveRes.getResponse().getContentAsString()).get("saveId").asText();

        mockMvc.perform(get("/api/lobby/saves").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].saveId").value(saveId));

        mockMvc.perform(post("/api/lobby/load")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"saveId\":\"" + saveId + "\"}"))
                .andExpect(status().isOk());

        // 6. Start the live game server & query full state
        mockMvc.perform(post("/api/lobby/start").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ONGOING"));

        // Give EhServer background thread a brief moment to initialize & publish first interaction
        MapLastState lastState = pollForPendingInteraction(session);
        assertEquals("ONGOING", lastState.json.get("status").asText());
        assertEquals("azathoth", lastState.json.get("ancientOneId").asText());
        assertTrue(lastState.json.has("boardMonsters"));
        assertTrue(lastState.json.has("leadAgentId"));
        assertNotNull(lastState.pendingInteractionId, "Human master should receive an interaction prompt");

        // 7. Answer the first interaction via REST /api/lobby/answer and verify async transition to move_destination
        String chosenOption = lastState.firstOption;
        String answerPayload = MAPPER.writeValueAsString(java.util.Map.of(
                "lobbyId", lobbyId,
                "interactionId", lastState.pendingInteractionId,
                "answer", chosenOption));
        mockMvc.perform(post("/api/lobby/answer")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(answerPayload))
                .andExpect(status().isOk());

        // Wait briefly for EhServer thread to process the answer and emit the next prompt (move_destination)
        String nextPhase = null;
        for (int i = 0; i < 30; i++) {
            MvcResult st = mockMvc.perform(get("/api/lobby/state").session(session))
                    .andExpect(status().isOk())
                    .andReturn();
            JsonNode stJson = MAPPER.readTree(st.getResponse().getContentAsString());
            JsonNode pi = stJson.get("pendingInteraction");
            if (pi != null && !pi.isNull() && pi.has("context") && pi.get("context").has("phase")) {
                nextPhase = pi.get("context").get("phase").asText();
                if ("move_destination".equals(nextPhase)) {
                    break;
                }
            }
            Thread.sleep(50);
        }
        assertEquals("move_destination", nextPhase, "answering MOVE via REST should advance server to move_destination");

        // 8. Cleanly leave lobby & stop server thread (bot-only lobby terminates when last human leaves)
        mockMvc.perform(post("/api/lobby/leave").session(session))
                .andExpect(status().isOk());
        assertNull(lobbyManager.getLobby(lobbyId), "lobby should terminate when last human leaves");

        // 9. Logout clears session locale attribute cleanly
        assertNotNull(session.getAttribute("locale"));
        mockMvc.perform(post("/api/auth/logout").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value("true"));
        assertNull(session.getAttribute("locale"), "logout must remove 'locale' attribute from session");
    }

    @Test
    void authUsersEndpointNeverExposesPasswordHashesAndStaticDataHonorsExplicitLocale() throws Exception {
        MockHttpSession session = new MockHttpSession();
        String login = "safeuser_" + System.nanoTime();
        mockMvc.perform(post("/api/auth/register")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"login\":\"" + login + "\",\"password\":\"topsecret123\"}"))
                .andExpect(status().isOk());

        MvcResult usersRes = mockMvc.perform(get("/api/auth/users"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode usersArr = MAPPER.readTree(usersRes.getResponse().getContentAsString());
        assertTrue(usersArr.isArray() && !usersArr.isEmpty());
        for (JsonNode u : usersArr) {
            assertFalse(u.has("password"), "/api/auth/users must never expose password field: " + u);
        }

        // Explicit locale lookup: RU returns Russian gameName, EN returns English gameName
        MvcResult ruRes = mockMvc.perform(get("/api/static/data").param("lang", "ru").session(session))
                .andExpect(status().isOk())
                .andReturn();
        assertEquals("Древний Ужас", MAPPER.readTree(ruRes.getResponse().getContentAsString()).get("gameName").asText());

        MvcResult enRes = mockMvc.perform(get("/api/static/data").param("lang", "en").session(session))
                .andExpect(status().isOk())
                .andReturn();
        assertEquals("Eldritch Horror", MAPPER.readTree(enRes.getResponse().getContentAsString()).get("gameName").asText());
    }

    private record MapLastState(JsonNode json, String pendingInteractionId, String firstOption) {}

    private MapLastState pollForPendingInteraction(MockHttpSession session) throws Exception {
        JsonNode last = null;
        for (int i = 0; i < 30; i++) {
            MvcResult res = mockMvc.perform(get("/api/lobby/state").session(session))
                    .andExpect(status().isOk())
                    .andReturn();
            last = MAPPER.readTree(res.getResponse().getContentAsString());
            JsonNode pending = last.get("pendingInteraction");
            if (pending != null && !pending.isNull() && pending.hasNonNull("interactionId")) {
                JsonNode opts = pending.get("options");
                String firstOpt = (opts != null && opts.isArray() && !opts.isEmpty())
                        ? opts.get(0).asText()
                        : "REST";
                return new MapLastState(last, pending.get("interactionId").asText(), firstOpt);
            }
            Thread.sleep(100);
        }
        assertNotNull(last);
        return new MapLastState(last, null, null);
    }
}
