package com.eldritch.logic;

public class EhDecision {
    public enum Type {
        WAIT_FOR_INPUT,
        AUTO_PROGRESS,
        GAME_OVER
    }

    private final Type type;
    private final String agentId;
    private final Interraction interraction;
    private final int delayMs;

    private EhDecision(Type type, String agentId, Interraction interraction, int delayMs) {
        this.type = type;
        this.agentId = agentId;
        this.interraction = interraction;
        this.delayMs = delayMs;
    }

    public static EhDecision waitForInput(String agentId, Interraction interraction, int delayMs) {
        return new EhDecision(Type.WAIT_FOR_INPUT, agentId, interraction, delayMs);
    }

    public static EhDecision autoProgress(int delayMs) {
        return new EhDecision(Type.AUTO_PROGRESS, null, null, delayMs);
    }

    public static EhDecision gameOver() {
        return new EhDecision(Type.GAME_OVER, null, null, 0);
    }

    public Type getType() {
        return type;
    }

    public String getAgentId() {
        return agentId;
    }

    public Interraction getInterraction() {
        return interraction;
    }

    public int getDelayMs() {
        return delayMs;
    }
}
