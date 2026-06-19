import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class Main {
    private static final List<String> history = new ArrayList<>();
    private static final Map<Integer, BackgroundJob> backgroundJobs =
            new HashMap<>();

    private static Path currentDirectory =
            Paths.get(System.getProperty("user.dir"))
                    .toAbsolutePath()
                    .normalize();

    private static long nextJobSequence = 1;

    private static class ParsedInput {
        final List<List<String>> pipeline;
        final boolean background;
        final String command;

        ParsedInput(
                List<List<String>> pipeline,
                boolean background,
                String command
        ) {
            this.pipeline = pipeline;
            this.background = background;
            this.command = command;
        }
    }

    private static class BackgroundJob {
        final int number;
        final List<Process> processes;
        final String command;
        final long sequence;

        BackgroundJob(
                int number,
                List<Process> processes,
                String command,
                long sequence
        ) {
            this.number = number;
            this.processes = processes;
            this.command = command;
            this.sequence = sequence;
        }

        boolean isAlive() {
            for (Process process : processes) {
                if (process.isAlive()) {
                    return true;
                }
            }

            return false;
        }
    }

    public static void main(String[] args) throws Exception {
        BufferedReader reader =
                new BufferedReader(
                        new InputStreamReader(System.in)
                );

        while (true) {
            reportCompletedJobs();

            System.out.print("$ ");
            System.out.flush();

            String input = reader.readLine();

            if (input == null) {
                break;
            }

            if (input.trim().isEmpty()) {
                continue;
            }

            history.add(input);

            ParsedInput parsedInput =
                    parseInput(input);

            if (parsedInput.pipeline.isEmpty()) {
                continue;
            }

            if (parsedInput.background) {
                executeBackgroundPipeline(
                        parsedInput.pipeline,
                        parsedInput.command
                );
            } else if (parsedInput.pipeline.size() == 1) {
                if (executeSingleCommand(
                        parsedInput.pipeline.get(0)
                )) {
                    break;
                }
            } else {
                executePipeline(
                        parsedInput.pipeline
                );
            }
        }
    }

    private static boolean executeSingleCommand(
            List<String> commandParts
    ) {
        if (commandParts.isEmpty()) {
            return false;
        }

        String command =
                commandParts.get(0);

        switch (command) {
            case "exit":
                return true;

            case "echo":
                System.out.println(
                        commandParts.size() > 1
                                ? String.join(
                                        " ",
                                        commandParts.subList(
                                                1,
                                                commandParts.size()
                                        )
                                )
                                : ""
                );
                break;

            case "pwd":
                System.out.println(
                        currentDirectory
                );
                break;

            case "cd":
                changeDirectory(
                        commandParts
                );
                break;

            case "type":
                handleType(
                        commandParts
                );
                break;

            case "history":
                handleHistory(
                        commandParts
                );
                break;

            case "jobs":
                handleJobs();
                break;

            default:
                executeExternalCommand(
                        commandParts
                );
                break;
        }

        return false;
    }

    private static void executeBackgroundPipeline(
            List<List<String>> pipeline,
            String originalCommand
    ) {
        List<ProcessBuilder> builders =
                createProcessBuilders(
                        pipeline
                );

        if (builders == null
                || builders.isEmpty()) {
            return;
        }

        try {
            for (ProcessBuilder builder : builders) {
                builder.redirectError(
                        ProcessBuilder.Redirect.INHERIT
                );
            }

            builders
                    .get(builders.size() - 1)
                    .redirectOutput(
                            ProcessBuilder.Redirect.INHERIT
                    );

            List<Process> processes;

            if (builders.size() == 1) {
                processes =
                        new ArrayList<>();

                processes.add(
                        builders.get(0).start()
                );
            } else {
                processes =
                        ProcessBuilder.startPipeline(
                                builders
                        );
            }

            try {
                processes
                        .get(0)
                        .getOutputStream()
                        .close();
            } catch (Exception ignored) {
            }

            int jobNumber =
                    getAvailableJobNumber();

            BackgroundJob job =
                    new BackgroundJob(
                            jobNumber,
                            processes,
                            originalCommand,
                            nextJobSequence++
                    );

            backgroundJobs.put(
                    jobNumber,
                    job
            );

            System.out.println(
                    "[" + jobNumber + "] "
                            + processes.get(0).pid()
            );

            System.out.flush();
        } catch (Exception exception) {
            System.out.println(
                    pipeline.get(0).get(0)
                            + ": command not found"
            );
        }
    }

    private static void executePipeline(
            List<List<String>> pipeline
    ) {
        List<ProcessBuilder> builders =
                createProcessBuilders(
                        pipeline
                );

        if (builders == null
                || builders.isEmpty()) {
            return;
        }

        try {
            for (ProcessBuilder builder : builders) {
                builder.redirectError(
                        ProcessBuilder.Redirect.INHERIT
                );
            }

            builders
                    .get(builders.size() - 1)
                    .redirectOutput(
                            ProcessBuilder.Redirect.INHERIT
                    );

            List<Process> processes =
                    ProcessBuilder.startPipeline(
                            builders
                    );

            if (processes.isEmpty()) {
                return;
            }

            try {
                processes
                        .get(0)
                        .getOutputStream()
                        .close();
            } catch (Exception ignored) {
            }

            for (Process process : processes) {
                process.waitFor();
            }
        } catch (Exception exception) {
            System.out.println(
                    pipeline.get(0).get(0)
                            + ": command not found"
            );
        }
    }

    private static List<ProcessBuilder>
    createProcessBuilders(
            List<List<String>> pipeline
    ) {
        List<ProcessBuilder> builders =
                new ArrayList<>();

        for (List<String> commandParts : pipeline) {
            if (commandParts.isEmpty()) {
                return null;
            }

            List<String> preparedCommand =
                    preparePipelineCommand(
                            commandParts
                    );

            if (preparedCommand == null) {
                System.out.println(
                        commandParts.get(0)
                                + ": command not found"
                );

                return null;
            }

            ProcessBuilder builder =
                    new ProcessBuilder(
                            preparedCommand
                    );

            builder.directory(
                    currentDirectory.toFile()
            );

            builders.add(
                    builder
            );
        }

        return builders;
    }

    private static List<String> preparePipelineCommand(
            List<String> commandParts
    ) {
        String command =
                commandParts.get(0);

        switch (command) {
            case "echo":
                return prepareEchoCommand(
                        commandParts
                );

            case "pwd":
                return List.of(
                        "/bin/sh",
                        "-c",
                        "printf '%s\\n' "
                                + shellQuote(
                                        currentDirectory.toString()
                                )
                );

            case "type":
                return prepareTypeCommand(
                        commandParts
                );

            case "history":
                return prepareHistoryCommand(
                        commandParts
                );

            case "jobs":
                return prepareJobsCommand();

            case "exit":
                return List.of(
                        "/bin/sh",
                        "-c",
                        "exit 0"
                );

            case "cd":
                return List.of(
                        "/bin/sh",
                        "-c",
                        "true"
                );

            default:
                String executablePath =
                        findExecutable(
                                command
                        );

                if (executablePath == null) {
                    return null;
                }

                List<String> result =
                        new ArrayList<>(
                                commandParts
                        );

                result.set(
                        0,
                        executablePath
                );

                return result;
        }
    }

    private static List<String> prepareEchoCommand(
            List<String> commandParts
    ) {
        String output =
                commandParts.size() > 1
                        ? String.join(
                                " ",
                                commandParts.subList(
                                        1,
                                        commandParts.size()
                                )
                        )
                        : "";

        return List.of(
                "/bin/sh",
                "-c",
                "printf '%s\\n' "
                        + shellQuote(output)
        );
    }

    private static List<String> prepareTypeCommand(
            List<String> commandParts
    ) {
        if (commandParts.size() < 2) {
            return List.of(
                    "/bin/sh",
                    "-c",
                    "true"
            );
        }

        String target =
                commandParts.get(1);

        String output;

        if (isBuiltin(target)) {
            output =
                    target
                            + " is a shell builtin";
        } else {
            String executablePath =
                    findExecutable(target);

            output =
                    executablePath == null
                            ? target + ": not found"
                            : target
                                    + " is "
                                    + executablePath;
        }

        return List.of(
                "/bin/sh",
                "-c",
                "printf '%s\\n' "
                        + shellQuote(output)
        );
    }

    private static List<String> prepareHistoryCommand(
            List<String> commandParts
    ) {
        int count =
                getHistoryCount(
                        commandParts
                );

        int startIndex =
                Math.max(
                        0,
                        history.size() - count
                );

        StringBuilder output =
                new StringBuilder();

        for (int i = startIndex;
             i < history.size();
             i++) {
            output.append(
                    String.format(
                            "%5d  %s%n",
                            i + 1,
                            history.get(i)
                    )
            );
        }

        return List.of(
                "/bin/sh",
                "-c",
                "printf '%s' "
                        + shellQuote(
                                output.toString()
                        )
        );
    }

    private static List<String> prepareJobsCommand() {
        String output =
                buildJobsOutputAndRemoveCompleted();

        return List.of(
                "/bin/sh",
                "-c",
                "printf '%s' "
                        + shellQuote(output)
        );
    }

    private static void executeExternalCommand(
            List<String> commandParts
    ) {
        String command =
                commandParts.get(0);

        String executablePath =
                findExecutable(command);

        if (executablePath == null) {
            System.out.println(
                    command
                            + ": command not found"
            );

            return;
        }

        try {
            List<String> processCommand =
                    new ArrayList<>(
                            commandParts
                    );

            processCommand.set(
                    0,
                    executablePath
            );

            ProcessBuilder builder =
                    new ProcessBuilder(
                            processCommand
                    );

            builder.directory(
                    currentDirectory.toFile()
            );

            builder.inheritIO();

            Process process =
                    builder.start();

            process.waitFor();
        } catch (Exception exception) {
            System.out.println(
                    command
                            + ": command not found"
            );
        }
    }

    private static void handleHistory(
            List<String> commandParts
    ) {
        int count =
                getHistoryCount(
                        commandParts
                );

        int startIndex =
                Math.max(
                        0,
                        history.size() - count
                );

        for (int i = startIndex;
             i < history.size();
             i++) {
            System.out.printf(
                    "%5d  %s%n",
                    i + 1,
                    history.get(i)
            );
        }
    }

    private static int getHistoryCount(
            List<String> commandParts
    ) {
        int count =
                history.size();

        if (commandParts.size() > 1) {
            try {
                count =
                        Integer.parseInt(
                                commandParts.get(1)
                        );

                if (count < 0) {
                    count = 0;
                }
            } catch (NumberFormatException ignored) {
            }
        }

        return count;
    }

    private static void handleJobs() {
        System.out.print(
                buildJobsOutputAndRemoveCompleted()
        );

        System.out.flush();
    }

    private static String
    buildJobsOutputAndRemoveCompleted() {
        List<BackgroundJob> jobs =
                getJobsByNumber();

        Map<Integer, Character> markers =
                getJobMarkers();

        List<Integer> completedJobNumbers =
                new ArrayList<>();

        StringBuilder output =
                new StringBuilder();

        for (BackgroundJob job : jobs) {
            boolean alive =
                    job.isAlive();

            String status =
                    alive
                            ? "Running"
                            : "Done";

            output.append(
                    String.format(
                            "[%d]%c  %-24s%s &%n",
                            job.number,
                            markers.getOrDefault(
                                    job.number,
                                    ' '
                            ),
                            status,
                            job.command
                    )
            );

            if (!alive) {
                completedJobNumbers.add(
                        job.number
                );
            }
        }

        for (int jobNumber
                : completedJobNumbers) {
            backgroundJobs.remove(
                    jobNumber
            );
        }

        return output.toString();
    }

    private static void reportCompletedJobs() {
        if (backgroundJobs.isEmpty()) {
            return;
        }

        Map<Integer, Character> markers =
                getJobMarkers();

        List<BackgroundJob> completedJobs =
                new ArrayList<>();

        for (BackgroundJob job
                : backgroundJobs.values()) {
            if (!job.isAlive()) {
                completedJobs.add(job);
            }
        }

        completedJobs.sort(
                Comparator.comparingInt(
                        job -> job.number
                )
        );

        for (BackgroundJob job
                : completedJobs) {
            System.out.printf(
                    "[%d]%c  %-24s%s%n",
                    job.number,
                    markers.getOrDefault(
                            job.number,
                            ' '
                    ),
                    "Done",
                    job.command
            );
        }

        for (BackgroundJob job
                : completedJobs) {
            backgroundJobs.remove(
                    job.number
            );
        }

        if (!completedJobs.isEmpty()) {
            System.out.flush();
        }
    }

    private static List<BackgroundJob>
    getJobsByNumber() {
        List<BackgroundJob> jobs =
                new ArrayList<>(
                        backgroundJobs.values()
                );

        jobs.sort(
                Comparator.comparingInt(
                        job -> job.number
                )
        );

        return jobs;
    }

    private static Map<Integer, Character>
    getJobMarkers() {
        List<BackgroundJob> jobs =
                new ArrayList<>(
                        backgroundJobs.values()
                );

        jobs.sort(
                Comparator.comparingLong(
                        (BackgroundJob job)
                                -> job.sequence
                ).reversed()
        );

        Map<Integer, Character> markers =
                new HashMap<>();

        if (!jobs.isEmpty()) {
            markers.put(
                    jobs.get(0).number,
                    '+'
            );
        }

        if (jobs.size() > 1) {
            markers.put(
                    jobs.get(1).number,
                    '-'
            );
        }

        return markers;
    }

    private static int getAvailableJobNumber() {
        int number = 1;

        while (backgroundJobs.containsKey(number)) {
            number++;
        }

        return number;
    }

    private static void changeDirectory(
            List<String> commandParts
    ) {
        String directory;

        if (commandParts.size() < 2) {
            directory =
                    System.getenv("HOME");

            if (directory == null) {
                directory =
                        System.getProperty(
                                "user.home"
                        );
            }
        } else {
            directory =
                    commandParts.get(1);
        }

        if (directory.equals("~")) {
            String home =
                    System.getenv("HOME");

            if (home == null) {
                home =
                        System.getProperty(
                                "user.home"
                        );
            }

            directory = home;
        } else if (directory.startsWith("~/")) {
            String home =
                    System.getenv("HOME");

            if (home == null) {
                home =
                        System.getProperty(
                                "user.home"
                        );
            }

            directory =
                    home
                            + directory.substring(1);
        }

        Path targetPath =
                Paths.get(directory);

        if (!targetPath.isAbsolute()) {
            targetPath =
                    currentDirectory.resolve(
                            targetPath
                    );
        }

        targetPath =
                targetPath
                        .toAbsolutePath()
                        .normalize();

        if (Files.isDirectory(targetPath)) {
            currentDirectory =
                    targetPath;
        } else {
            System.out.println(
                    "cd: "
                            + directory
                            + ": No such file or directory"
            );
        }
    }

    private static void handleType(
            List<String> commandParts
    ) {
        if (commandParts.size() < 2) {
            return;
        }

        String target =
                commandParts.get(1);

        if (isBuiltin(target)) {
            System.out.println(
                    target
                            + " is a shell builtin"
            );

            return;
        }

        String executablePath =
                findExecutable(target);

        if (executablePath != null) {
            System.out.println(
                    target
                            + " is "
                            + executablePath
            );
        } else {
            System.out.println(
                    target
                            + ": not found"
            );
        }
    }

    private static boolean isBuiltin(
            String command
    ) {
        return command.equals("exit")
                || command.equals("echo")
                || command.equals("type")
                || command.equals("pwd")
                || command.equals("cd")
                || command.equals("history")
                || command.equals("jobs");
    }

    private static String findExecutable(
            String command
    ) {
        if (command.contains("/")) {
            Path executable =
                    Paths.get(command);

            if (!executable.isAbsolute()) {
                executable =
                        currentDirectory.resolve(
                                executable
                        );
            }

            executable =
                    executable
                            .toAbsolutePath()
                            .normalize();

            if (Files.isRegularFile(executable)
                    && Files.isExecutable(executable)) {
                return executable.toString();
            }

            return null;
        }

        String pathVariable =
                System.getenv("PATH");

        if (pathVariable == null) {
            return null;
        }

        String[] directories =
                pathVariable.split(
                        File.pathSeparator
                );

        for (String directory : directories) {
            Path executable =
                    Paths.get(
                            directory,
                            command
                    );

            if (Files.isRegularFile(executable)
                    && Files.isExecutable(executable)) {
                return executable.toString();
            }
        }

        return null;
    }

    private static String shellQuote(
            String value
    ) {
        return "'"
                + value.replace(
                        "'",
                        "'\"'\"'"
                )
                + "'";
    }

    private static ParsedInput parseInput(
            String input
    ) {
        int lastIndex =
                input.length() - 1;

        while (lastIndex >= 0
                && Character.isWhitespace(
                        input.charAt(lastIndex)
                )) {
            lastIndex--;
        }

        boolean background =
                lastIndex >= 0
                        && input.charAt(lastIndex) == '&'
                        && isOutsideQuotes(
                                input,
                                lastIndex
                        );

        String commandText =
                background
                        ? input.substring(
                                0,
                                lastIndex
                        ).trim()
                        : input.trim();

        return new ParsedInput(
                parsePipeline(commandText),
                background,
                commandText
        );
    }

    private static boolean isOutsideQuotes(
            String input,
            int targetIndex
    ) {
        boolean insideSingleQuotes =
                false;

        boolean insideDoubleQuotes =
                false;

        boolean escaping =
                false;

        for (int i = 0;
             i < targetIndex;
             i++) {
            char character =
                    input.charAt(i);

            if (escaping) {
                escaping = false;
                continue;
            }

            if (character == '\\'
                    && !insideSingleQuotes) {
                escaping = true;
                continue;
            }

            if (character == '\''
                    && !insideDoubleQuotes) {
                insideSingleQuotes =
                        !insideSingleQuotes;
            } else if (character == '"'
                    && !insideSingleQuotes) {
                insideDoubleQuotes =
                        !insideDoubleQuotes;
            }
        }

        return !insideSingleQuotes
                && !insideDoubleQuotes;
    }

    private static List<List<String>> parsePipeline(
            String input
    ) {
        List<List<String>> pipeline =
                new ArrayList<>();

        List<String> currentCommand =
                new ArrayList<>();

        StringBuilder currentToken =
                new StringBuilder();

        boolean insideSingleQuotes =
                false;

        boolean insideDoubleQuotes =
                false;

        boolean escaping =
                false;

        boolean tokenStarted =
                false;

        for (int i = 0;
             i < input.length();
             i++) {
            char character =
                    input.charAt(i);

            if (escaping) {
                currentToken.append(
                        character
                );

                tokenStarted = true;
                escaping = false;
                continue;
            }

            if (character == '\\'
                    && !insideSingleQuotes) {
                if (insideDoubleQuotes
                        && i + 1 < input.length()) {
                    char nextCharacter =
                            input.charAt(i + 1);

                    if (nextCharacter == '\\'
                            || nextCharacter == '"'
                            || nextCharacter == '$'
                            || nextCharacter == '`') {
                        escaping = true;
                    } else {
                        currentToken.append(
                                character
                        );

                        tokenStarted = true;
                    }
                } else {
                    escaping = true;
                }

                continue;
            }

            if (character == '\''
                    && !insideDoubleQuotes) {
                insideSingleQuotes =
                        !insideSingleQuotes;

                tokenStarted = true;
                continue;
            }

            if (character == '"'
                    && !insideSingleQuotes) {
                insideDoubleQuotes =
                        !insideDoubleQuotes;

                tokenStarted = true;
                continue;
            }

            if (character == '|'
                    && !insideSingleQuotes
                    && !insideDoubleQuotes) {
                if (tokenStarted) {
                    currentCommand.add(
                            currentToken.toString()
                    );

                    currentToken.setLength(0);
                    tokenStarted = false;
                }

                if (!currentCommand.isEmpty()) {
                    pipeline.add(
                            currentCommand
                    );

                    currentCommand =
                            new ArrayList<>();
                }

                continue;
            }

            if (Character.isWhitespace(character)
                    && !insideSingleQuotes
                    && !insideDoubleQuotes) {
                if (tokenStarted) {
                    currentCommand.add(
                            currentToken.toString()
                    );

                    currentToken.setLength(0);
                    tokenStarted = false;
                }

                continue;
            }

            currentToken.append(
                    character
            );

            tokenStarted = true;
        }

        if (escaping) {
            currentToken.append('\\');
            tokenStarted = true;
        }

        if (tokenStarted) {
            currentCommand.add(
                    currentToken.toString()
            );
        }

        if (!currentCommand.isEmpty()) {
            pipeline.add(
                    currentCommand
            );
        }

        return pipeline;
    }
}