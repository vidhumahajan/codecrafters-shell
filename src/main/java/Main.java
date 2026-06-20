import java.util.Scanner;
import java.nio.file.Path;
import java.nio.file.Paths;

public class Main {
    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);

        // Keep reading commands until the shell is terminated
        while (true) {
            System.out.print("$ ");
            
            // Handle end of file (Ctrl+D)
            if (!scanner.hasNextLine()) {
                break;
            }
            
            String input = scanner.nextLine().trim();

            // Ignore empty input
            if (input.isEmpty()) {
                continue;
            }

            // Implement the 'pwd' builtin
            if (input.equals("pwd")) {
                // Get the absolute path of the current directory
                String currentWorkingDirectory = Paths.get("").toAbsolutePath().toString();
                System.out.println(currentWorkingDirectory);
            } 
            // Add your other commands (like exit) here
            else if (input.equals("exit")) {
                break;
            } 
            // Fallback for unknown commands
            else {
                System.out.println(input + ": command not found");
            }
        }
        
        scanner.close();
    }
}