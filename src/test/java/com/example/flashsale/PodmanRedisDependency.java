package com.example.flashsale;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.TimeUnit;

final class PodmanRedisDependency {

    static final String HOST = "127.0.0.1";
    static final int PORT = 6380;

    private static final String CONTAINER_NAME = "d-flashsale-redis";
    private static final String IMAGE = "docker.io/library/redis:8-alpine";

    private static volatile boolean started;

    private PodmanRedisDependency() {
    }

    static synchronized void ensureStarted() {
        if (started) {
            return;
        }
        requirePodman();
        if (containerExists()) {
            if (!containerRunning()) {
                run("podman", "start", CONTAINER_NAME);
            }
        } else {
            run(
                "podman", "run", "-d",
                "--name", CONTAINER_NAME,
                "-p", HOST + ":" + PORT + ":6379",
                IMAGE,
                "redis-server", "--save", "", "--appendonly", "no"
            );
        }
        waitForRedis();
        started = true;
    }

    private static void requirePodman() {
        try {
            Process process = new ProcessBuilder("podman", "--version").start();
            if (!process.waitFor(10, TimeUnit.SECONDS) || process.exitValue() != 0) {
                throw new IllegalStateException("podman is required for this integration test");
            }
        } catch (IOException exception) {
            throw new IllegalStateException("podman is required for this integration test", exception);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while checking podman availability", exception);
        }
    }

    private static boolean containerExists() {
        return exitCode("podman", "container", "exists", CONTAINER_NAME) == 0;
    }

    private static boolean containerRunning() {
        String output = run("podman", "inspect", "-f", "{{.State.Running}}", CONTAINER_NAME);
        return "true".equals(output.trim());
    }

    private static void waitForRedis() {
        Instant deadline = Instant.now().plus(Duration.ofSeconds(30));
        while (Instant.now().isBefore(deadline)) {
            if (exitCode("podman", "exec", CONTAINER_NAME, "redis-cli", "ping") == 0) {
                return;
            }
            sleep();
        }
        throw new IllegalStateException("Timed out waiting for Podman Redis container " + CONTAINER_NAME);
    }

    private static void sleep() {
        try {
            Thread.sleep(500);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for Redis", exception);
        }
    }

    private static int exitCode(String... command) {
        try {
            Process process = new ProcessBuilder(command)
                .redirectErrorStream(true)
                .start();
            if (!process.waitFor(30, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                return -1;
            }
            return process.exitValue();
        } catch (IOException exception) {
            return -1;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return -1;
        }
    }

    private static String run(String... command) {
        try {
            Process process = new ProcessBuilder(command)
                .redirectErrorStream(true)
                .start();
            boolean exited = process.waitFor(120, TimeUnit.SECONDS);
            byte[] output = process.getInputStream().readAllBytes();
            String text = new String(output, StandardCharsets.UTF_8);
            if (!exited) {
                process.destroyForcibly();
                throw new IllegalStateException("Command timed out: " + List.of(command));
            }
            if (process.exitValue() != 0) {
                throw new IllegalStateException("Command failed: " + List.of(command) + "\n" + text);
            }
            return text;
        } catch (IOException exception) {
            throw new IllegalStateException("Command failed: " + List.of(command), exception);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Command interrupted: " + List.of(command), exception);
        }
    }
}
