package com.eldritch.console;

import com.eldritch.EldritchHorrorApplication;
import com.eldritch.logic.HeadlessGameRunner;
import com.eldritch.logic.HeadlessGameRunner.Mode;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

public final class HeadlessConsoleMain {

    private HeadlessConsoleMain() {
    }

    public static void main(String[] args) {
        Mode mode = Mode.BOT_VS_BOT;
        int maxSteps = 500;
        String ancientOneId = null;
        if (args != null && args.length > 0) {
            String modeArg = args[0] == null ? "" : args[0].trim().toLowerCase();
            if ("human".equals(modeArg)) {
                mode = Mode.HUMAN_SOLO;
            } else if ("human-bot".equals(modeArg)) {
                mode = Mode.HUMAN_VS_BOT;
            } else if ("bots".equals(modeArg) || "bot-bot".equals(modeArg)) {
                mode = Mode.BOT_VS_BOT;
            }
        }
        if (args != null && args.length > 1) {
            String second = args[1] == null ? "" : args[1].trim();
            try {
                maxSteps = Integer.parseInt(second);
                if (args.length > 2 && args[2] != null && !args[2].trim().isBlank()) {
                    ancientOneId = args[2].trim().toLowerCase();
                }
            } catch (NumberFormatException ignored) {
                if (!second.isBlank()) {
                    ancientOneId = second.toLowerCase();
                }
            }
        }

        try (ConfigurableApplicationContext context = new SpringApplicationBuilder(EldritchHorrorApplication.class)
                .web(WebApplicationType.NONE)
                .run(args)) {
            HeadlessGameRunner runner = context.getBean(HeadlessGameRunner.class);
            if (ancientOneId != null && !ancientOneId.isBlank()) {
                runner.runSimulation(mode, maxSteps, true, ancientOneId);
            } else {
                runner.runSimulation(mode, maxSteps);
            }
        }
    }
}

