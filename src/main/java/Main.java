import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.PrintStream;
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
            if (!scanner.hasNextLine()) break;
            String input = scanner.nextLine();

            List<String> rawTokens = parseInput(input);

            if (rawTokens.isEmpty()) {
                continue;
            }

            // --- 1. Redirection Parsing Phase ---
            String redirectFile = null;
            List<String> tokens = new ArrayList<>();

            for (int i = 0; i < rawTokens.size(); i++) {
                String token = rawTokens.get(i);
                if (token.equals(">") || token.equals("1>")) {
                    if (i + 1 < rawTokens.size()) {
                        redirectFile = rawTokens.get(i + 1);
                        i++; // Skip the filename so it is not treated as a command argument
                    }
                } else {
                    tokens.add(token);
                }
            }

            if (tokens.isEmpty()) {
                continue; // Handles case where input was only "> file.txt"
            }

            String command = tokens.get(0);

            // --- 2. Stream Setup (For Built-ins) ---
            PrintStream out = System.out;
            if (redirectFile != null) {
                // Ensure file paths are resolved relative to the shell's simulated working directory
                File outFile = new File(redirectFile);
                if (!outFile.isAbsolute()) {
                    outFile = new File(currentDirectory, redirectFile);
                }
                
                // Create parent directories if they don't exist
                if (outFile.getParentFile() != null) {
                    outFile.getParentFile().mkdirs();
                }
                
                // FileOutputStream inherently creates the file or overwrites it
                out = new PrintStream(new FileOutputStream(outFile));
            }

            // --- 3. Command Execution Phase ---
            if (command.equals("exit")) {
                if (out != System.out) out.close();
                break;
            }

            else if (command.equals("echo")) {
                for (int i = 1; i < tokens.size(); i++) {
                    if (i > 1) out.print(" ");
                    out.print(tokens.get(i));
                }
                out.println();
            }

            else if (command.equals("pwd")) {
                out.println(currentDirectory.getCanonicalPath());
            }

            else if (command.equals("cd")) {
                if (tokens.size() > 1) {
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
                        // Errors always print to terminal (System.out/err), NOT the redirected file
                        System.out.println("cd: " + dir + ": No such file or directory");
                    }
                }
            }

            else if (command.equals("type")) {
                if (tokens.size() > 1) {
                    String targetCommand = tokens.get(1);

                    if (targetCommand.equals("echo")
                            || targetCommand.equals("exit")
                            || targetCommand.equals("type")
                            || targetCommand.equals("pwd")
                            || targetCommand.equals("cd")) {

                        out.println(targetCommand + " is a shell builtin");
                    }
                    else {
                        String executable = findExecutable(targetCommand);

                        if (executable != null) {
                            out.println(targetCommand + " is " + executable);
                        }
                        else {
                            // The 'not found' message in 'type' is treated as standard output in this shell context
                            out.println(targetCommand + ": not found");
                        }
                    }
                }
            }

            else {
                // --- External Command Execution ---
                String executable = findExecutable(command);

                if (executable != null) {
                    try {
                        ProcessBuilder pb = new ProcessBuilder(tokens)
                                .directory(currentDirectory);

                        if (redirectFile != null) {
                            File outFile = new File(redirectFile);
                            if (!outFile.isAbsolute()) {
                                outFile = new File(currentDirectory, redirectFile);
                            }
                            // Route stdout to the file at the OS level
                            pb.redirectOutput(outFile);
                            // CRITICAL: Keep stderr pointing to the terminal
                            pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                            // Keep stdin pointing to the terminal
                            pb.redirectInput(ProcessBuilder.Redirect.INHERIT);
                        } else {
                            // No redirection, behave normally
                            pb.inheritIO();
                        }

                        Process process = pb.start();
                        process.waitFor();
                    }
                    catch (IOException e) {
                        System.out.println(input + ": command not found");
                    }
                }
                else {
                    // Shell-level errors always print to terminal
                    System.out.println(command + ": command not found");
                }
            }

            // --- 4. Cleanup ---
            if (out != System.out) {
                out.close();
            }
        }
    }
}