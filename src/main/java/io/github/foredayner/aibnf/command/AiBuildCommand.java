package io.github.foredayner.aibnf.command;

import io.github.foredayner.aibnf.ai.AiController;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

public class AiBuildCommand {

    public static void register() {

        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent event) -> {
            var dispatcher = event.getDispatcher();

            dispatcher.register(
                literal("aibuild")
                    .requires(source -> source.hasPermission(io.github.foredayner.aibnf.network.AiNetworking.OP_LEVEL))
                    .then(literal("--web")
                        .then(argument("prompt", StringArgumentType.greedyString())
                            .executes(context -> executeBuild(context.getSource(), StringArgumentType.getString(context, "prompt"), true))
                        )
                    )
                    .then(argument("prompt", StringArgumentType.greedyString())
                        .executes(context -> executeBuild(context.getSource(), StringArgumentType.getString(context, "prompt"), false))
                    )
            );
        });
    }

    private static int executeBuild(CommandSourceStack source, String rawPrompt, boolean webFlag) {
        // Flags may come in any order before the prompt: --web, --object, --gear=<kind>.
        String prompt = rawPrompt.trim();
        boolean useWebSearch = webFlag;
        String mode = "build";
        String motion = "";
        boolean pixel = false;
        while (true) {
            if (prompt.startsWith("--web ")) {
                useWebSearch = true;
                prompt = prompt.substring(6).trim();
            } else if (prompt.startsWith("--object ")) {
                mode = "object";
                prompt = prompt.substring(9).trim();
            } else if (prompt.startsWith("--pixel ")) {
                pixel = true;
                prompt = prompt.substring(8).trim();
            } else if (prompt.startsWith("--motion=") && prompt.indexOf(' ') > 0) {
                motion = prompt.substring(9, prompt.indexOf(' '));
                prompt = prompt.substring(prompt.indexOf(' ') + 1).trim();
            } else if (prompt.startsWith("--gear=") && prompt.indexOf(' ') > 0) {
                mode = "gear:" + io.github.foredayner.aibnf.content.GearKind.of(prompt.substring(7, prompt.indexOf(' '))).id();
                prompt = prompt.substring(prompt.indexOf(' ') + 1).trim();
            } else {
                break;
            }
        }
        if (pixel && mode.startsWith("gear:")) {
            mode += ":pixel"; // 모양: 픽셀 (pixel art)
        }
        // Equipment effect fields ride after the request: "<request>||hit:<text>||idle:<text>".
        String fxHit = "";
        String fxIdle = "";
        int idle = prompt.indexOf("||idle:");
        if (idle >= 0) {
            fxIdle = prompt.substring(idle + 7).trim();
            prompt = prompt.substring(0, idle).trim();
        }
        int hit = prompt.indexOf("||hit:");
        if (hit >= 0) {
            fxHit = prompt.substring(hit + 6).trim();
            prompt = prompt.substring(0, hit).trim();
        }
        final String finalHit = fxHit;
        final String finalIdle = fxIdle;
        final String finalPrompt = prompt;
        final String finalMode = mode;
        final boolean web = useWebSearch;
        final String finalMotion = motion;
        source.sendSuccess(
            () -> Component.literal("AI " + finalMode + " request" + (web ? " (web search)" : "") + ": " + finalPrompt),
            false
        );
        AiController.requestBuild(source.getPlayer(), finalPrompt, web, finalMode, finalHit, finalIdle, finalMotion);
        return 1;
    }
}
