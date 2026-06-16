package com.eldritch.logic;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public class Interraction {
    /**
     * {@link EhLogic} записывает сюда {@link Map} с полями активного следователя для консольного вывода
     * (ключ совпадает с именем константы).
     */
    public static final String CTX_INVESTIGATOR_CONSOLE = "investigatorConsole";

    private final String interactionId;
    private final String title;
    private final String prompt;
    private final List<String> options;
    private final Map<String, Object> context;

    public Interraction(String title, String prompt, List<String> options, Map<String, Object> context) {
        this.interactionId = UUID.randomUUID().toString();
        this.title = title;
        this.prompt = prompt;
        this.options = options;
        this.context = context;
    }

    public String getInteractionId() {
        return interactionId;
    }

    public String getTitle() {
        return title;
    }

    public String getPrompt() {
        return prompt;
    }

    public List<String> getOptions() {
        return options;
    }

    public Map<String, Object> getContext() {
        return context;
    }
}
