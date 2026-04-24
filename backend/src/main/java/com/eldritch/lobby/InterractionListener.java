package com.eldritch.lobby;

public interface InterractionListener {
    void onAnswerReceived(String playerId, String interactionId, String answer);

}
