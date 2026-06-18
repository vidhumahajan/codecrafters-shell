import java.io.File;
import java.util.Scanner;

public class Main {

    private static String findExecutable(String cmd) {
        String pathEnv = System.getenv("PATH");
        if (pathEnv == null) {
            return null;
        }

        String[] paths = pathEnv.split(File.pathSeparator);

        for (String dir : paths) {
            File file = new File(dir, cmd);

            if (file.exists() && file.canExecute()) {
                return file.getAbsolutePath();
            }
        }

        return null;
    }

    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");
            String commandLine = scanner.nextLine();

            // exit builtin
            if (commandLine.equals("exit")) {
                break;
            }

            // pwd builtin
            if (commandLine.equals("pwd")) {
                System.out.println(System.getProperty("user.dir"));
                continue;
            }

            // echo builtin
            if (commandLine.startsWith("echo ")) {
                System.out.println(commandLine.substring(5));
                continue;
            }

            // type builtin
            if (commandLine.startsWith("type ")) {
                String cmd = commandLine.substring(5);

                if (cmd.equals("echo")
                        || cmd.equals("exit")
                        || cmd.equals("type")
                        || cmd.equals("pwd")) {

                    System.out.println(cmd + " is a shell builtin");
                } else {
                    String path = findExecutable(cmd);

                    if (path != null) {
                        System.out.println(cmd + " is " + path);
                    } else {
                        System.out.println(cmd + ": not found");
                    }
                }
                continue;
            }

            // External command execution
            String[] parts = commandLine.split(" ");
            String executable = findExecutable(parts[0]);

            if (executable != null) {
                Process process = new ProcessBuilder(parts).inheritIO().start();

                process.waitFor();
            } else {
                System.out.println(parts[0] + ": command not found");
            }
        }

        scanner.close();
    }
}
