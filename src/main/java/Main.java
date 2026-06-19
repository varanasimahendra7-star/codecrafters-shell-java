import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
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

    public static List<String> parseInput(String input) {
        List<String> tokens = new ArrayList<>();
        StringBuilder current = new StringBuilder();

        boolean inSingleQuotes = false;
        boolean inDoubleQuotes = false;

        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);

            if (!inSingleQuotes && c == '\\') {
                if (i + 1 < input.length()) {
                    current.append(input.charAt(i + 1));
                    i++;
                }
            }
            else if (c == '\'' && !inDoubleQuotes) {
                inSingleQuotes = !inSingleQuotes;
            }
            else if (c == '"' && !inSingleQuotes) {
                inDoubleQuotes = !inDoubleQuotes;
            }
            else if (Character.isWhitespace(c) && !inSingleQuotes && !inDoubleQuotes) {
                if (current.length() > 0) {
                    tokens.add(current.toString());
                    current.setLength(0);
                }
            }
            else {
                current.append(c);
            }
        }

        if (current.length() > 0) {
            tokens.add(current.toString());
        }

        return tokens;
    }

    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");
            String input = scanner.nextLine();

            List<String> tokens = parseInput(input);

            if (tokens.isEmpty()) {
                continue;
            }

            if (tokens.get(0).equals("exit")) {
                break;
            }

            else if (tokens.get(0).equals("echo")) {
                for (int i = 1; i < tokens.size(); i++) {
                    if (i > 1) System.out.print(" ");
                    System.out.print(tokens.get(i));
                }
                System.out.println();
            }

            else if (tokens.get(0).equals("pwd")) {
                System.out.println(currentDirectory.getCanonicalPath());
            }

            else if (tokens.get(0).equals("cd")) {
                String dir = tokens.get(1);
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
                }
                else {
                    System.out.println("cd: " + dir + ": No such file or directory");
                }
            }

            else if (tokens.get(0).equals("type")) {
                String command = tokens.get(1);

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
                String executable = findExecutable(tokens.get(0));

                if (executable != null) {
                    try {
                        Process process = new ProcessBuilder(tokens)
                                .directory(currentDirectory)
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