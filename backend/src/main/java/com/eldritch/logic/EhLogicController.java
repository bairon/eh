package com.eldritch.logic;

import com.eldritch.lobby.EhLobby;
import com.eldritch.lobby.EhLobbyManager;
import com.eldritch.user.UserData;
import com.eldritch.user.UserService;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.messaging.handler.annotation.DestinationVariable;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.stereotype.Controller;

import java.util.Map;

@Controller
public class EhLogicController {
    private static final Logger logger = LogManager.getLogger(EhLogicController.class);
    private final EhLobbyManager lobbyManager;
    private final UserService userService;

    @Autowired
    public EhLogicController(EhLobbyManager lobbyManager, UserService userService) {
        this.lobbyManager = lobbyManager;
        this.userService = userService;
    }

    @MessageMapping("/topic/lobby/{lobbyId}/answer")
    public void interract(@Payload Map<String, Object> payload, @DestinationVariable String lobbyId, SimpMessageHeaderAccessor headerAccessor) {
        EhLobby lobby = lobbyManager.getLobby(lobbyId);
        if (lobby == null || lobby.getServer() == null || payload == null) {
            logger.warn("Received answer for unknown lobby {} or empty payload", lobbyId);
            return;
        }
        String userId = null;
        String principalName = null;
        if (headerAccessor != null && headerAccessor.getUser() != null) {
            principalName = headerAccessor.getUser().getName();
            UserData userData = userService.getUserDataByLogin(principalName);
            userId = userData != null ? userData.getId() : principalName;
        } else if (payload.get("agentId") instanceof String rawAgentId && !rawAgentId.isBlank()) {
            if (lobby.hasAgent(rawAgentId)) {
                userId = rawAgentId;
            }
        }
        if (userId == null) {
            logger.warn("Received answer without authenticated user for lobby {}", lobbyId);
            return;
        }
        String interactionId = (String) payload.get("interactionId");
        String answer = (String) payload.get("answer");

        logger.info("Incoming answer lobby={} principal={} userId={} interaction={} answer={}",
                lobbyId, principalName, userId, interactionId, answer);
        if (interactionId != null && answer != null) {
            lobby.getServer().onAnswerReceived(userId, interactionId, answer);
        }
    }


}
