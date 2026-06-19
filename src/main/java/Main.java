import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Scanner;

public class Main {

    private static File currentDirectory = new File(System.getProperty("user.dir"));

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
                System.out.println(currentDirectory.getCanonicalPath());
            }

            else if (tokens[0].equals("cd")) {
                String dir = tokens[1];
                File newDirectory;

                if (dir.equals("~")) {
                    newDirectory = new File(System.getenv("HOME"));
                }
                else if (new File(dir).isAbsolute()) {
                    newDirectory = new File(dir);
                }
                else {
                    newDirectory = new File(currentDirectory, dir);
                }

                if (newDirectory.exists() && newDirectory.isDirectory()) {
                    currentDirectory = newDirectory.getCanonicalFile();
                } else {
                    System.out.println("cd: " + dir + ": No such file or directory");
                }
            }

            else if (tokens[0].equals("type")) {
                String command = tokens[1];

                if (command.equals("echo")
                        || command.equals("exit")
                        || command.equals("type")
                        || command.equals("pwd")
                        || command.equals("cd")) {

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
                                .directory(currentDirectory)
                                .inheritIO()
                                .start();

                        process.waitFor();

                    } catch (IOException e) {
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