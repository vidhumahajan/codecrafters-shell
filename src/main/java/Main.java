import java.io.*;
import java.util.*;

public class Main {
    public static void main(String[] args) throws Exception {
        BufferedReader reader = new BufferedReader(new InputStreamReader(System.in));
        String line;

        while (true) {
            System.out.print("$ ");
            System.out.flush();
            line = reader.readLine();
            if (line == null) break;
            line = line.trim();
            if (line.isEmpty()) continue;

            if (line.contains("|")) {
                handlePipeline(line);
            } else {
                handleCommand(line, System.in, System.out);
            }
        }
    }

    private static void handlePipeline(String line) throws Exception {
        String[] commands = line.split("\\|");
        List<Process> processes = new ArrayList<>();
        InputStream lastOutput = null;

        for (int i = 0; i < commands.length; i++) {
            String cmd = commands[i].trim();
            String[] parts = parseArgs(cmd);

            ProcessBuilder pb = new ProcessBuilder(parts);
            pb.environment().putAll(System.getenv());
            pb.redirectErrorStream(false);

            if (i == 0) {
                pb.redirectInput(ProcessBuilder.Redirect.INHERIT);
            }
            if (i == commands.length - 1) {
                pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
            }

            Process p = pb.start();

            if (lastOutput != null) {
                final InputStream in = lastOutput;
                final OutputStream out = p.getOutputStream();
                Thread t = new Thread(() -> {
                    try {
                        in.transferTo(out);
                        out.close();
                    } catch (IOException ignored) {}
                });
                t.start();
            }

            lastOutput = p.getInputStream();
            processes.add(p);
        }

        if (lastOutput != null) {
            lastOutput.transferTo(System.out);
            System.out.flush();
        }

        for (Process p : processes) {
            p.waitFor();
        }
    }

    private static void handleCommand(String line, InputStream in, OutputStream out) throws Exception {
        String[] parts = parseArgs(line);
        if (parts.length == 0) return;

        String cmd = parts[0];

        switch (cmd) {
            case "exit": {
                int code = parts.length > 1 ? Integer.parseInt(parts[1]) : 0;
                System.exit(code);
                break;
            }
            case "echo": {
                PrintStream ps = new PrintStream(out);
                ps.println(String.join(" ", Arrays.copyOfRange(parts, 1, parts.length)));
                ps.flush();
                break;
            }
            case "pwd": {
                PrintStream pwdOut = new PrintStream(out);
                pwdOut.println(System.getProperty("user.dir"));
                pwdOut.flush();
                break;
            }
            case "cd": {
                String dir = parts.length > 1 ? parts[1] : System.getProperty("user.home");
                if (dir.equals("~")) dir = System.getProperty("user.home");
                File f = new File(dir);
                if (!f.isAbsolute()) f = new File(System.getProperty("user.dir"), dir);
                if (f.exists() && f.isDirectory()) {
                    System.setProperty("user.dir", f.getCanonicalPath());
                } else {
                    System.err.println("cd: " + dir + ": No such file or directory");
                }
                break;
            }
            case "type": {
                PrintStream typeOut = new PrintStream(out);
                if (parts.length > 1) {
                    String target = parts[1];
                    List<String> builtins = Arrays.asList("echo", "exit", "pwd", "cd", "type");
                    if (builtins.contains(target)) {
                        typeOut.println(target + " is a shell builtin");
                    } else {
                        String found = findInPath(target);
                        if (found != null) typeOut.println(target + " is " + found);
                        else typeOut.println(target + ": not found");
                    }
                    typeOut.flush();
                }
                break;
            }
            default: {
                ProcessBuilder pb = new ProcessBuilder(parts);
                pb.environment().putAll(System.getenv());
                pb.directory(new File(System.getProperty("user.dir")));

                if (in == System.in) {
                    pb.redirectInput(ProcessBuilder.Redirect.INHERIT);
                }

                Process p = pb.start();

                if (in != System.in) {
                    final InputStream inputSrc = in;
                    Thread inThread = new Thread(() -> {
                        try {
                            inputSrc.transferTo(p.getOutputStream());
                            p.getOutputStream().close();
                        } catch (IOException ignored) {}
                    });
                    inThread.start();
                }

                p.getInputStream().transferTo(out);
                p.getErrorStream().transferTo(System.err);
                p.waitFor();
                break;
            }
        }
    }

    private static String findInPath(String cmd) {
        String pathEnv = System.getenv("PATH");
        if (pathEnv == null) return null;
        for (String dir : pathEnv.split(":")) {
            File f = new File(dir, cmd);
            if (f.exists() && f.canExecute()) return f.getAbsolutePath();
        }
        return null;
    }

    private static String[] parseArgs(String input) {
        List<String> args = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inSingle = false, inDouble = false;

        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if (c == '\'' && !inDouble) {
                inSingle = !inSingle;
            } else if (c == '"' && !inSingle) {
                inDouble = !inDouble;
            } else if (c == '\\' && !inSingle && i + 1 < input.length()) {
                current.append(input.charAt(++i));
            } else if (c == ' ' && !inSingle && !inDouble) {
                if (current.length() > 0) {
                    args.add(current.toString());
                    current.setLength(0);
                }
            } else {
                current.append(c);
            }
        }

        if (current.length() > 0) args.add(current.toString());
        return args.toArray(new String[0]);
    }
}