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
            try {
                maxSteps = Integer.parseInt(args[1]);
            } catch (NumberFormatException ignored) {
                // Keep default maxSteps.
            }
        }

        try (ConfigurableApplicationContext context = new SpringApplicationBuilder(EldritchHorrorApplication.class)
                .web(WebApplicationType.NONE)
                .run(args)) {
            HeadlessGameRunner runner = context.getBean(HeadlessGameRunner.class);
            runner.runSimulation(mode, maxSteps);
        }
    }
}

