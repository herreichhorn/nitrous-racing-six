package com.rr6.recomp;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Makes the game on a computer the way the app does on the device, with the
 * computer's own tools. See android/scripts/test_builder.sh.
 *
 *   translator compiler linker libraries kit.zip default.xex folder [stop after ms]
 */
final class GameBuilderTest {
    public static void main(String[] args) throws Exception {
        File folder = new File(args[6]);
        File program = new File(folder, "program");
        AtomicBoolean cancelled = new AtomicBoolean();
        if (args.length > 7) {
            Thread stopper = new Thread(() -> {
                try {
                    Thread.sleep(Long.parseLong(args[7]));
                } catch (InterruptedException e) {
                    return;
                }
                cancelled.set(true);
            });
            stopper.setDaemon(true);
            stopper.start();
        }
        GameBuilder.Tools tools = new GameBuilder.Tools(new File(args[0]),
                Arrays.asList(args[1]), Arrays.asList(args[2]), new File(args[3]));
        long start = System.nanoTime();
        try (InputStream kit = new FileInputStream(args[4])) {
            GameBuilder.build(tools, kit, new File(args[5]), new File(folder, "build"), program,
                    new File(folder, "logs/build.log"), Runtime.getRuntime().availableProcessors(),
                    cancelled, (step, fraction) ->
                            System.out.printf("%s %.2f%n", step, fraction));
        } catch (IOException e) {
            System.out.println("ERROR " + e.getMessage());
        }
        System.out.printf("%.1f s, program there: %b, build folder left: %b%n",
                (System.nanoTime() - start) / 1e9, GameBuilder.library(program).isFile(),
                new File(folder, "build").exists());
    }
}
