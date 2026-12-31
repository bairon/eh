package com.eldritch.lobby;

import com.eldritch.user.UserData;
import com.eldritch.user.UserService;
import com.eldritch.session.GameSaveService;
import jakarta.servlet.http.HttpSession;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/lobby")
public class EhLobbyController {
    private static final Logger logger = LogManager.getLogger(EhLobbyController.class);
    private final EhLobbyManager lobbyManager;
    private final SimpMessagingTemplate messagingTemplate;
    private final UserService userService;

    @Autowired
    public EhLobbyController(EhLobbyManager lobbyManager, SimpMessagingTemplate messagingTemplate, UserService userService) {
        this.lobbyManager = lobbyManager;
        this.messagingTemplate = messagingTemplate;
        this.userService = userService;
    }

    @GetMapping("/list")
    public ResponseEntity<List<LobbyInfo>> list() {
        return ResponseEntity.ok(lobbyManager.list());
    }

    @PostMapping("/check")
    public ResponseEntity<LobbyInfo> check(HttpSession session) {
        String userId = (String) session.getAttribute("userId");
        try {
            if (userId != null) {
                EhLobby lobby = lobbyManager.findByUserId(userId);
                if (lobby != null) {
                    return ResponseEntity.ok(lobby.info());
                }
            }
        } catch (RuntimeException e) {
            logger.error("Failed to check game for userId: " + userId, e);
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).build();
        }
        return ResponseEntity.ok().build();
    }

    @GetMapping("/state")
    public ResponseEntity<Map<String, Object>> gameState(HttpSession session) {
        String userId = (String) session.getAttribute("userId");
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        EhLobby lobby = lobbyManager.findByUserId(userId);
        if (lobby == null) {
            return ResponseEntity.notFound().build();
        }
        if (lobby.getServer() == null) {
            return ResponseEntity.status(HttpStatus.CONFLICT).build();
        }
        return ResponseEntity.ok(lobby.getServer().getCurrentState());
    }

    @PostMapping("/answer")
    public ResponseEntity<Map<String, Object>> answer(@RequestBody Map<String, String> request, HttpSession session) {
        String userId = (String) session.getAttribute("userId");
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        String lobbyId = request.get("lobbyId");
        String interactionId = request.get("interactionId");
        String answer = request.get("answer");
        if (interactionId == null || answer == null) {
            return ResponseEntity.badRequest().build();
        }
        EhLobby lobby = (lobbyId != null && !lobbyId.isBlank())
                ? lobbyManager.getLobby(lobbyId)
                : lobbyManager.findByUserId(userId);
        if (lobby == null || lobby.getServer() == null || !lobby.hasAgent(userId)) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
        }
        lobby.getServer().onAnswerReceived(userId, interactionId, answer);
        return ResponseEntity.ok(lobby.getServer().getCurrentState());
    }

    @PostMapping("/add-bot")
    public ResponseEntity<LobbyInfo> addBot(@RequestBody(required = false) Map<String, String> request, HttpSession session) {
        Object rawUserId = session.getAttribute("userId");
        if (rawUserId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        String userId = rawUserId.toString();
        EhLobby lobby = lobbyManager.findByUserId(userId);
        if (lobby == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
        }
        EhAgent requester = lobby.getAgent(userId);
        if (requester == null || !requester.isMaster()) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        try {
            String nickname = request != null ? request.get("nickname") : null;
            String investigatorId = request != null ? request.get("investigatorId") : null;
            if (investigatorId == null || investigatorId.isBlank()) {
                var invs = lobby.getServer().getInvestigatorService() != null
                        ? lobby.getServer().getInvestigatorService().getInvestigators()
                        : java.util.List.<com.eldritch.investigator.InvestigatorTemplate>of();
                for (var t : invs) {
                    boolean taken = lobby.info().getAgents().stream().anyMatch(a -> t.getId().equalsIgnoreCase(a.getInvestigatorId()));
                    if (!taken) {
                        investigatorId = t.getId();
                        break;
                    }
                }
            }
            lobby.addBotAgent(nickname, investigatorId);
            LobbyInfo info = lobby.info();
            messagingTemplate.convertAndSend("/topic/ehlobby/" + lobby.getId(), info);
            return ResponseEntity.ok(info);
        } catch (IllegalStateException e) {
            return ResponseEntity.badRequest().build();
        }
    }

    @PostMapping("/config")
    public ResponseEntity<LobbyInfo> configureLobby(@RequestBody Map<String, Object> request, HttpSession session) {
        Object rawUserId = session.getAttribute("userId");
        if (rawUserId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        String userId = rawUserId.toString();
        EhLobby lobby = lobbyManager.findByUserId(userId);
        if (lobby == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
        }
        EhAgent requester = lobby.getAgent(userId);
        if (requester == null || !requester.isMaster() || lobby.getServer().isStarted()) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        String ancientId = request.get("ancientId") != null ? request.get("ancientId").toString() : null;
        Boolean allowDup = request.get("allowDuplicateInvestigators") instanceof Boolean b ? b : null;
        lobby.configure(ancientId, allowDup);
        LobbyInfo info = lobby.info();
        messagingTemplate.convertAndSend("/topic/ehlobby/" + lobby.getId(), info);
        return ResponseEntity.ok(info);
    }

    @PostMapping("/save")
    public ResponseEntity<Map<String, Object>> saveGame(HttpSession session) {
        Object rawUserId = session.getAttribute("userId");
        if (rawUserId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        String userId = rawUserId.toString();
        EhLobby lobby = lobbyManager.findByUserId(userId);
        if (lobby == null || lobby.getServer() == null) {
            return ResponseEntity.notFound().build();
        }
        if (lobbyManager.getGameSaveService() == null) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
        }
        var saved = lobbyManager.getGameSaveService().saveLobby(lobby, userId);
        Map<String, Object> resp = new java.util.LinkedHashMap<>();
        resp.put("saveId", saved.getId());
        resp.put("lobbyId", saved.getLobbyId());
        resp.put("ancientOneId", saved.getAncientOneId());
        resp.put("status", saved.getStatus());
        resp.put("roundNumber", saved.getRoundNumber());
        resp.put("savedAt", saved.getSavedAt() != null ? saved.getSavedAt().toString() : null);
        return ResponseEntity.ok(resp);
    }

    @GetMapping("/saves")
    public ResponseEntity<java.util.List<Map<String, Object>>> listSaves(HttpSession session) {
        Object rawUserId = session.getAttribute("userId");
        if (rawUserId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        if (lobbyManager.getGameSaveService() == null) {
            return ResponseEntity.ok(java.util.List.of());
        }
        return ResponseEntity.ok(lobbyManager.getGameSaveService().listSaves(rawUserId.toString()));
    }

    @PostMapping("/load")
    public ResponseEntity<Map<String, Object>> loadSave(@RequestBody Map<String, String> request, HttpSession session) {
        Object rawUserId = session.getAttribute("userId");
        if (rawUserId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        String userId = rawUserId.toString();
        String saveId = request.get("saveId");
        EhLobby lobby = lobbyManager.findByUserId(userId);
        if (lobby == null || lobby.getServer() == null || lobbyManager.getGameSaveService() == null) {
            return ResponseEntity.notFound().build();
        }
        if (saveId == null || !lobbyManager.getGameSaveService().restoreIntoLobby(saveId, lobby)) {
            return ResponseEntity.badRequest().build();
        }
        return ResponseEntity.ok(lobby.getServer().getCurrentState());
    }

    @PostMapping(value = "/create")
    public ResponseEntity<LobbyInfo> create(@RequestBody Map<String, String> request, HttpSession session) {
        logger.info("/create:" + session.getId());
        String gameName = request.get("gameName");
        String userId = (String) session.getAttribute("userId");

        if (gameName == null || gameName.isBlank() || userId == null) {
            return ResponseEntity.badRequest().build();
        }

        UserData userData = userService.getUserDataById(userId);
        if (userData == null) {
            return ResponseEntity.badRequest().build();
        }

        EhLobby newOrExistingLobby = lobbyManager.create(gameName, userData);
        session.setAttribute("lobbyId", newOrExistingLobby.getId());


        return ResponseEntity.ok(newOrExistingLobby.info());
    }
    @PostMapping("/join")
    public ResponseEntity<LobbyInfo> join(@RequestBody Map<String, String> request, HttpSession session) {
        String lobbyId = request.get("lobbyId");
        Object rawUserId = session.getAttribute("userId");
        if (rawUserId == null || lobbyId == null || lobbyId.isBlank()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        String userId = rawUserId.toString();
        try {
            UserData userData = userService.getUserDataById(userId);
            if (userData == null) {
                return ResponseEntity.badRequest().build();
            }
            EhLobby joined = lobbyManager.join(lobbyId, userData);
            if (joined == null) {
                return ResponseEntity.notFound().build();
            }
            LobbyInfo lobbyInfo = joined.info();
            session.setAttribute("lobbyId", lobbyId);
            messagingTemplate.convertAndSend("/topic/ehlobby/" + lobbyInfo.getId(), lobbyInfo);
            return ResponseEntity.ok(lobbyInfo);
        } catch (RuntimeException e) {
            logger.error("Failed to join with user id: " + userId, e);
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).build();
        }
    }

    @PostMapping("/leave")
    public ResponseEntity<Void> leave(HttpSession session) {
        Object rawUserId = session.getAttribute("userId");
        if (rawUserId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        String userId = rawUserId.toString();

        EhLobby lobby = lobbyManager.leave(userId);
        session.removeAttribute("lobbyId");
        if (lobby != null) {
            messagingTemplate.convertAndSend("/topic/ehlobby/" + lobby.getId(), lobby.info());
        }
        return ResponseEntity.ok().build();
    }

    @PostMapping("/kick")
    public ResponseEntity<LobbyInfo> kick(@RequestBody Map<String, String> request, HttpSession session) {

        String kickUserId = request.get("kickUserId");
        Object rawUserId = session.getAttribute("userId");
        if (rawUserId == null || kickUserId == null || kickUserId.isBlank()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        String userId = rawUserId.toString();
        try {
            EhLobby lobby = lobbyManager.kick(kickUserId, userId);
            if (lobby != null) {
                LobbyInfo lobbyInfo = lobby.info();
                messagingTemplate.convertAndSend("/topic/ehlobby/" + lobby.getId(), lobbyInfo);
                return ResponseEntity.ok(lobbyInfo);
            } else {
                return ResponseEntity.badRequest().build();
            }
        } catch (RuntimeException e) {
            logger.error("Failed to kick with user id: " + kickUserId + " with user " + userId, e);
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).build();
        }
    }

    @PostMapping("/start")
    public ResponseEntity<Object> start(HttpSession session) {
        Object rawUserId = session.getAttribute("userId");
        if (rawUserId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body("Unauthorized");
        }
        String userId = rawUserId.toString();
        EhLobby lobby = lobbyManager.findByUserId(userId);
        if (lobby == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body("Lobby not found");
        }
        EhAgent agent = lobby.getAgent(userId);
        if (agent == null || !agent.isMaster()) {
            return ResponseEntity.badRequest().body("You are not allowed to start the game");
        }
        try {
            lobby.start();
        } catch (IllegalArgumentException | IllegalStateException e) {
            logger.warn("Cannot start lobby {}: {}", lobby.getId(), e.getMessage());
            return ResponseEntity.badRequest().body(e.getMessage());
        }
        LobbyInfo lobbyInfo = lobby.info();
        messagingTemplate.convertAndSend("/topic/ehlobby/" + lobby.getId(), lobbyInfo);
        return ResponseEntity.ok().body(lobbyInfo);

    }

}