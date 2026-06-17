import java.io.File;
import java.util.Scanner;
import java.util.Set;

public class Main {
    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);
        Set<String> builtins = Set.of("echo", "exit", "type");

        while (true) {
            System.out.print("$ ");

            if (!scanner.hasNextLine()) {
                break;
            }

            String command = scanner.nextLine();

            if (command.equals("exit")) {
                break;
            }

            if (command.startsWith("echo ")) {
                System.out.println(command.substring(5));
            } else if (command.startsWith("type ")) {
                String commandName = command.substring(5);

                if (builtins.contains(commandName)) {
                    System.out.println(commandName + " is a shell builtin");
                } else {
                    String path = findExecutable(commandName);

                    if (path != null) {
                        System.out.println(commandName + " is " + path);
                    } else {
                        System.out.println(commandName + ": not found");
                    }
                }
            } else {
                System.out.println(command + ": command not found");
            }
        }
    }

    private static String findExecutable(String commandName) {
        String pathVariable = System.getenv("PATH");

        if (pathVariable == null) {
            return null;
        }

        String[] directories = pathVariable.split(File.pathSeparator);

        for (String directory : directories) {
            File file = new File(directory, commandName);

            if (file.isFile() && file.canExecute()) {
                return file.getAbsolutePath();
            }
        }

        return null;
    }
}