import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Scanner;

public class Main {

    public static String findExecutable(String command) {
        String pathEnv = System.getenv("PATH");
        String[] dirs = pathEnv.split(File.pathSeparator);

        for (String dir : dirs) {
            Path path = Path.of(dir, command);

            if (Files.exists(path) && Files.isExecutable(path)) {
                return path.toAbsolutePath().toString();
            }
        }

        return null;
    }

    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");
            String input = scanner.nextLine();

            String[] tokens = input.split(" ");

            if (tokens[0].equals("exit")) {
                break;
            }
            else if (tokens[0].equals("echo")) {
                System.out.println(input.substring(5));
            }
            else if (tokens[0].equals("pwd")) {
                System.out.println(System.getProperty("user.dir"));
            }
            else if (tokens[0].equals("type")) {
                String command = tokens[1];

                if (command.equals("echo")
                        || command.equals("exit")
                        || command.equals("type")
                        || command.equals("pwd")) {
                    System.out.println(command + " is a shell builtin");
                }
                else {
                    String executable = findExecutable(command);

                    if (executable != null) {
                        System.out.println(command + " is " + executable);
                    }
                    else {
                        System.out.println(command + ": not found");
                    }
                }
            }
            else {
                String executable = findExecutable(tokens[0]);

                if (executable != null) {
                    try {
                        List<String> command = Arrays.asList(tokens);

                        Process process = new ProcessBuilder(command)
                                .inheritIO()
                                .start();

                        process.waitFor();
                    }
                    catch (IOException e) {
                        System.out.println(input + ": command not found");
                    }
                }
                else {
                    System.out.println(input + ": command not found");
                }
            }
        }
    }
}