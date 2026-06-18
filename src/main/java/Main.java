package handlers;

import dto.ParsedCommand;
import utils.DirectoryScanner;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static constants.Constants.*;

public class CommandRegistry {
    private static final List<String> historyState = new ArrayList<>();

    private static final Map<String, CommandHandler> handlers = Map.of(
            echo, (cmd, input, output) ->
                    output.println(String.join(" ", cmd.args())),

            pwd, (cmd, input, output) ->
                    output.println(DirectoryScanner.getWorkingDirectory()),

            cd, (cmd, input, output) ->
                    DirectoryScanner.changeDirectory(cmd.args()),

            type, (cmd, input, output) ->
                    handleType(
                            cmd.args().isEmpty()
                                    ? ""
                                    : cmd.args().get(0),
                            output
                    ),

            exit, (cmd, input, output) ->
                    System.exit(0),

            history, (cmd, input, output) ->
                    handleHistory(cmd, output)
    );

    public static void addToHistory(String input) {
        historyState.add(input);
    }

    public static void run(
            List<ParsedCommand> commands,
            PrintStream finalOutput
    ) {
        InputStream previousOutput = System.in;
        List<Process> runningProcesses = new ArrayList<>();
        List<Thread> activeThreads = new ArrayList<>();

        try {
            for (int i = 0; i < commands.size(); i++) {
                ParsedCommand command = commands.get(i);
                boolean isLast = i == commands.size() - 1;

                OutputStream currentOutput;
                InputStream nextInput = null;

                if (isLast) {
                    currentOutput = finalOutput;
                } else {
                    PipedInputStream pipedInput = new PipedInputStream();
                    PipedOutputStream pipedOutput =
                            new PipedOutputStream(pipedInput);

                    nextInput = pipedInput;
                    currentOutput = pipedOutput;
                }

                if (handlers.containsKey(command.command())) {
                    createErrorRedirectFile(command, finalOutput);

                    handleBuiltin(
                            command,
                            previousOutput,
                            currentOutput,
                            isLast,
                            activeThreads
                    );
                } else {
                    ProcessBuilder processBuilder =
                            createBuilder(command);

                    Process process = processBuilder.start();
                    runningProcesses.add(process);

                    if (previousOutput != System.in) {
                        bridgeStreamsThreaded(
                                previousOutput,
                                process.getOutputStream(),
                                activeThreads
                        );
                    } else {
                        process.getOutputStream().close();
                    }

                    if (isLast) {
                        copyStream(
                                process.getInputStream(),
                                currentOutput
                        );
                    } else {
                        bridgeStreamsThreaded(
                                process.getInputStream(),
                                currentOutput,
                                activeThreads
                        );
                    }
                }

                if (nextInput != null) {
                    previousOutput = nextInput;
                }
            }

            for (Process process : runningProcesses) {
                process.waitFor();
            }

            for (Thread thread : activeThreads) {
                thread.join();
            }
        } catch (Exception exception) {
            if (exception.getMessage() != null) {
                finalOutput.println(exception.getMessage());
            }
        }
    }

    private static void createErrorRedirectFile(
            ParsedCommand command,
            PrintStream finalOutput
    ) {
        if (command.stdErrRedirectFile() == null) {
            return;
        }

        File redirectFile =
                new File(String.valueOf(command.stdErrRedirectFile()));

        try {
            File parent = redirectFile.getParentFile();

            if (parent != null) {
                parent.mkdirs();
            }

            FileOutputStream fileOutputStream =
                    new FileOutputStream(
                            redirectFile,
                            command.append()
                    );

            fileOutputStream.close();
        } catch (IOException exception) {
            finalOutput.println(
                    "Error creating redirection file: "
                            + exception.getMessage()
            );
        }
    }

    private static void handleBuiltin(
            ParsedCommand command,
            InputStream input,
            OutputStream output,
            boolean isLast,
            List<Thread> activeThreads
    ) {
        CommandHandler handler =
                handlers.get(command.command());

        if (isLast) {
            PrintStream printStream =
                    new PrintStream(output, true);

            handler.handle(command, input, printStream);
            printStream.flush();
            return;
        }

        Thread thread = new Thread(() -> {
            PrintStream printStream =
                    new PrintStream(output, true);

            try {
                handler.handle(command, input, printStream);
                printStream.flush();
            } catch (Exception exception) {
                if (exception.getMessage() != null) {
                    System.err.println(exception.getMessage());
                }
            } finally {
                printStream.close();
            }
        });

        thread.start();
        activeThreads.add(thread);
    }

    private static void copyStream(
            InputStream input,
            OutputStream output
    ) throws IOException {
        byte[] buffer = new byte[8192];
        int bytesRead;

        try {
            while ((bytesRead = input.read(buffer)) != -1) {
                output.write(buffer, 0, bytesRead);
                output.flush();
            }
        } finally {
            input.close();
        }
    }

    private static void bridgeStreamsThreaded(
            InputStream input,
            OutputStream output,
            List<Thread> activeThreads
    ) {
        Thread thread = new Thread(() -> {
            byte[] buffer = new byte[8192];
            int bytesRead;

            try {
                while ((bytesRead = input.read(buffer)) != -1) {
                    output.write(buffer, 0, bytesRead);
                    output.flush();
                }
            } catch (IOException ignored) {
            } finally {
                try {
                    input.close();
                } catch (IOException ignored) {
                }

                try {
                    output.close();
                } catch (IOException ignored) {
                }
            }
        });

        thread.start();
        activeThreads.add(thread);
    }

    private static ProcessBuilder createBuilder(
            ParsedCommand parsedCommand
    ) {
        String path = System.getenv("PATH");

        String executablePath =
                DirectoryScanner.findExecutable(
                        parsedCommand.command(),
                        path
                );

        if (executablePath == null) {
            throw new IllegalArgumentException(
                    parsedCommand.command()
                            + ": command not found"
            );
        }

        List<String> commandArguments =
                new ArrayList<>();

        commandArguments.add(executablePath);
        commandArguments.addAll(parsedCommand.args());

        ProcessBuilder processBuilder =
                new ProcessBuilder(commandArguments);

        String workingDirectory =
                String.valueOf(
                        DirectoryScanner.getWorkingDirectory()
                );

        processBuilder.directory(
                new File(workingDirectory)
        );

        if (parsedCommand.stdErrRedirectFile() != null) {
            File redirectFile =
                    new File(
                            String.valueOf(
                                    parsedCommand.stdErrRedirectFile()
                            )
                    );

            if (parsedCommand.append()) {
                processBuilder.redirectError(
                        ProcessBuilder.Redirect.appendTo(
                                redirectFile
                        )
                );
            } else {
                processBuilder.redirectError(
                        ProcessBuilder.Redirect.to(
                                redirectFile
                        )
                );
            }
        } else {
            processBuilder.redirectError(
                    ProcessBuilder.Redirect.INHERIT
            );
        }

        return processBuilder;
    }

    private static void handleType(
            String argument,
            PrintStream printStream
    ) {
        if (argument.isEmpty()) {
            printStream.println("missing operand");
            return;
        }

        if (handlers.containsKey(argument)) {
            printStream.println(
                    argument + " is a shell builtin"
            );
            return;
        }

        String executablePath =
                DirectoryScanner.findExecutable(
                        argument,
                        System.getenv("PATH")
                );

        if (executablePath != null) {
            printStream.println(
                    argument + " is " + executablePath
            );
        } else {
            printStream.println(
                    argument + ": not found"
            );
        }
    }

    private static void handleHistory(
            ParsedCommand command,
            PrintStream printStream
    ) {
        if (historyState.isEmpty()) {
            return;
        }

        int historySize = historyState.size();

        if (!command.args().isEmpty()) {
            try {
                historySize =
                        Integer.parseInt(
                                command.args().get(0)
                        );
            } catch (NumberFormatException ignored) {
                historySize = historyState.size();
            }
        }

        if (historySize < 0) {
            historySize = 0;
        }

        int startIndex =
                Math.max(
                        0,
                        historyState.size() - historySize
                );

        for (
                int i = startIndex;
                i < historyState.size();
                i++
        ) {
            printStream.printf(
                    "%5d  %s%n",
                    i + 1,
                    historyState.get(i)
            );
        }

        printStream.flush();
    }
}