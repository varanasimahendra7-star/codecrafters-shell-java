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

    private static class Job {
        int id;
        Process process;
        String command;

        public Job(int id, Process process, String command) {
            this.id = id;
            this.process = process;
            this.command = command;
        }
    }

    private static List<Job> backgroundJobs = new ArrayList<>();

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

    private static void checkAndReapJobs(PrintStream out, boolean printRunning) {
        int size = backgroundJobs.size();
        List<Job> completedJobs = new ArrayList<>();

        for (int i = 0; i < size; i++) {
            Job job = backgroundJobs.get(i);
            char marker = ' ';
            
            if (i == size - 1) {
                marker = '+';
            } else if (i == size - 2) {
                marker = '-';
            }
            
            if (job.process.isAlive()) {
                if (printRunning) {
                    out.printf("[%d]%c  %-24s%s\n", job.id, marker, "Running", job.command);
                }
            } else {
                String cleanCommand = job.command;
                if (cleanCommand.endsWith(" &")) {
                    cleanCommand = cleanCommand.substring(0, cleanCommand.length() - 2);
                }
                
                out.printf("[%d]%c  %-24s%s\n", job.id, marker, "Done", cleanCommand);
                completedJobs.add(job);
            }
        }

        backgroundJobs.removeAll(completedJobs);
    }

    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);

        while (true) {
            checkAndReapJobs(System.out, false);

            System.out.print("$ ");
            if (!scanner.hasNextLine()) break;
            String input = scanner.nextLine();

            List<String> rawTokens = parseInput(input);

            if (rawTokens.isEmpty()) {
                continue;
            }

            boolean isBackground = false;
            if (rawTokens.get(rawTokens.size() - 1).equals("&")) {
                isBackground = true;
                rawTokens.remove(rawTokens.size() - 1);
            }

            if (rawTokens.isEmpty()) {
                continue;
            }

            // --- 1. Pipeline Interception ---
            int pipeIndex = -1;
            for (int i = 0; i < rawTokens.size(); i++) {
                if (rawTokens.get(i).equals("|")) {
                    pipeIndex = i;
                    break;
                }
            }

            if (pipeIndex != -1) {
                List<String> leftTokens = rawTokens.subList(0, pipeIndex);
                List<String> rightRawTokens = rawTokens.subList(pipeIndex + 1, rawTokens.size());

                if (leftTokens.isEmpty() || rightRawTokens.isEmpty()) {
                    continue; // Invalid pipe syntax
                }

                String redirectOutFile = null;
                String redirectErrFile = null;
                boolean appendOut = false;
                boolean appendErr = false;
                List<String> rightTokens = new ArrayList<>();

                // Parse standard output/error redirection for the right-hand command
                for (int i = 0; i < rightRawTokens.size(); i++) {
                    String token = rightRawTokens.get(i);
                    if (token.equals(">") || token.equals("1>")) {
                        if (i + 1 < rightRawTokens.size()) {
                            redirectOutFile = rightRawTokens.get(i + 1);
                            appendOut = false;
                            i++;
                        }
                    } else if (token.equals(">>") || token.equals("1>>")) {
                        if (i + 1 < rightRawTokens.size()) {
                            redirectOutFile = rightRawTokens.get(i + 1);
                            appendOut = true;
                            i++;
                        }
                    } else if (token.equals("2>")) {
                        if (i + 1 < rightRawTokens.size()) {
                            redirectErrFile = rightRawTokens.get(i + 1);
                            appendErr = false;
                            i++;
                        }
                    } else if (token.equals("2>>")) {
                        if (i + 1 < rightRawTokens.size()) {
                            redirectErrFile = rightRawTokens.get(i + 1);
                            appendErr = true;
                            i++;
                        }
                    } else {
                        rightTokens.add(token);
                    }
                }

                if (rightTokens.isEmpty()) continue;

                String exec1 = findExecutable(leftTokens.get(0));
                String exec2 = findExecutable(rightTokens.get(0));

                if (exec1 == null) {
                    System.out.println(leftTokens.get(0) + ": command not found");
                    continue;
                }
                if (exec2 == null) {
                    System.out.println(rightTokens.get(0) + ": command not found");
                    continue;
                }

                ProcessBuilder pb1 = new ProcessBuilder(leftTokens).directory(currentDirectory);
                ProcessBuilder pb2 = new ProcessBuilder(rightTokens).directory(currentDirectory);

                pb1.redirectInput(ProcessBuilder.Redirect.INHERIT);
                pb1.redirectError(ProcessBuilder.Redirect.INHERIT);
                pb2.redirectError(ProcessBuilder.Redirect.INHERIT);

                if (redirectOutFile != null) {
                    File outFile = new File(redirectOutFile);
                    if (!outFile.isAbsolute()) outFile = new File(currentDirectory, redirectOutFile);
                    if (outFile.getParentFile() != null) outFile.getParentFile().mkdirs();
                    
                    if (appendOut) {
                        pb2.redirectOutput(ProcessBuilder.Redirect.appendTo(outFile));
                    } else {
                        pb2.redirectOutput(outFile);
                    }
                } else {
                    pb2.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                }

                if (redirectErrFile != null) {
                    File errFile = new File(redirectErrFile);
                    if (!errFile.isAbsolute()) errFile = new File(currentDirectory, redirectErrFile);
                    if (errFile.getParentFile() != null) errFile.getParentFile().mkdirs();
                    
                    if (appendErr) {
                        pb2.redirectError(ProcessBuilder.Redirect.appendTo(errFile));
                    } else {
                        pb2.redirectError(errFile);
                    }
                } else {
                    pb2.redirectError(ProcessBuilder.Redirect.INHERIT);
                }

                try {
                    List<ProcessBuilder> pbs = new ArrayList<>();
                    pbs.add(pb1);
                    pbs.add(pb2);
                    
                    // Java 9+ feature that handles the OS-level pipe connection automatically
                    List<Process> processes = ProcessBuilder.startPipeline(pbs);
                    
                    Process firstProcess = processes.get(0);
                    Process lastProcess = processes.get(processes.size() - 1);

                    if (isBackground) {
                        int jobId = 1;
                        int insertIndex = backgroundJobs.size();
                        for (int i = 0; i < backgroundJobs.size(); i++) {
                            if (backgroundJobs.get(i).id == jobId) {
                                jobId++;
                            } else if (backgroundJobs.get(i).id > jobId) {
                                insertIndex = i;
                                break;
                            }
                        }
                        
                        System.out.println("[" + jobId + "] " + lastProcess.pid());
                        
                        StringBuilder cmdBuilder = new StringBuilder();
                        cmdBuilder.append(String.join(" ", leftTokens)).append(" | ").append(String.join(" ", rightTokens)).append(" &");
                        
                        backgroundJobs.add(insertIndex, new Job(jobId, lastProcess, cmdBuilder.toString()));
                    } else {
                        // Crucial: Only wait for the LAST process in the pipeline to prevent hanging
                        lastProcess.waitFor();
                        
                        // Spawn a daemon thread to wait for the first process to exit cleanly
                        // This prevents 'tail' from becoming a permanent zombie process in the OS.
                        Thread cleanup = new Thread(() -> {
                            try {
                                firstProcess.waitFor();
                            } catch (Exception e) {}
                        });
                        cleanup.setDaemon(true);
                        cleanup.start();
                    }
                } catch (Exception e) {
                    System.out.println("Error executing pipeline: " + e.getMessage());
                }

                continue; // Skip the single-command logic and immediately prompt again
            }

            // --- 2. Single Command Parsing & Execution ---
            String redirectOutFile = null;
            String redirectErrFile = null;
            boolean appendOut = false;
            boolean appendErr = false;
            List<String> tokens = new ArrayList<>();

            for (int i = 0; i < rawTokens.size(); i++) {
                String token = rawTokens.get(i);
                if (token.equals(">") || token.equals("1>")) {
                    if (i + 1 < rawTokens.size()) {
                        redirectOutFile = rawTokens.get(i + 1);
                        appendOut = false;
                        i++;
                    }
                } else if (token.equals(">>") || token.equals("1>>")) {
                    if (i + 1 < rawTokens.size()) {
                        redirectOutFile = rawTokens.get(i + 1);
                        appendOut = true;
                        i++;
                    }
                } else if (token.equals("2>")) {
                    if (i + 1 < rawTokens.size()) {
                        redirectErrFile = rawTokens.get(i + 1);
                        appendErr = false;
                        i++;
                    }
                } else if (token.equals("2>>")) {
                    if (i + 1 < rawTokens.size()) {
                        redirectErrFile = rawTokens.get(i + 1);
                        appendErr = true;
                        i++;
                    }
                } else {
                    tokens.add(token);
                }
            }

            if (tokens.isEmpty()) {
                continue;
            }

            String command = tokens.get(0);

            PrintStream out = System.out;
            if (redirectOutFile != null) {
                File outFile = new File(redirectOutFile);
                if (!outFile.isAbsolute()) {
                    outFile = new File(currentDirectory, redirectOutFile);
                }
                
                if (outFile.getParentFile() != null) {
                    outFile.getParentFile().mkdirs();
                }
                out = new PrintStream(new FileOutputStream(outFile, appendOut));
            }

            PrintStream err = System.err;
            if (redirectErrFile != null) {
                File errFile = new File(redirectErrFile);
                if (!errFile.isAbsolute()) {
                    errFile = new File(currentDirectory, redirectErrFile);
                }
                
                if (errFile.getParentFile() != null) {
                    errFile.getParentFile().mkdirs();
                }
                err = new PrintStream(new FileOutputStream(errFile, appendErr));
            }

            if (command.equals("exit")) {
                if (out != System.out) out.close();
                if (err != System.err) err.close();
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
                            || targetCommand.equals("cd")
                            || targetCommand.equals("jobs")) {

                        out.println(targetCommand + " is a shell builtin");
                    }
                    else {
                        String executable = findExecutable(targetCommand);

                        if (executable != null) {
                            out.println(targetCommand + " is " + executable);
                        }
                        else {
                            out.println(targetCommand + ": not found");
                        }
                    }
                }
            }

            else if (command.equals("jobs")) {
                checkAndReapJobs(out, true);
            }

            else {
                String executable = findExecutable(command);

                if (executable != null) {
                    try {
                        ProcessBuilder pb = new ProcessBuilder(tokens)
                                .directory(currentDirectory);

                        if (redirectOutFile != null) {
                            File outFile = new File(redirectOutFile);
                            if (!outFile.isAbsolute()) {
                                outFile = new File(currentDirectory, redirectOutFile);
                            }
                            
                            if (appendOut) {
                                pb.redirectOutput(ProcessBuilder.Redirect.appendTo(outFile));
                            } else {
                                pb.redirectOutput(outFile);
                            }
                        } else {
                            pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                        }

                        if (redirectErrFile != null) {
                            File errFile = new File(redirectErrFile);
                            if (!errFile.isAbsolute()) {
                                errFile = new File(currentDirectory, redirectErrFile);
                            }
                            
                            if (appendErr) {
                                pb.redirectError(ProcessBuilder.Redirect.appendTo(errFile));
                            } else {
                                pb.redirectError(errFile);
                            }
                        } else {
                            pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                        }

                        pb.redirectInput(ProcessBuilder.Redirect.INHERIT);

                        Process process = pb.start();
                        
                        if (isBackground) {
                            int jobId = 1;
                            int insertIndex = backgroundJobs.size();
                            
                            for (int i = 0; i < backgroundJobs.size(); i++) {
                                if (backgroundJobs.get(i).id == jobId) {
                                    jobId++;
                                } else if (backgroundJobs.get(i).id > jobId) {
                                    insertIndex = i;
                                    break;
                                }
                            }
                            
                            System.out.println("[" + jobId + "] " + process.pid());
                            
                            StringBuilder cmdBuilder = new StringBuilder();
                            for (int i = 0; i < tokens.size(); i++) {
                                cmdBuilder.append(tokens.get(i));
                                if (i < tokens.size() - 1) cmdBuilder.append(" ");
                            }
                            cmdBuilder.append(" &");
                            
                            backgroundJobs.add(insertIndex, new Job(jobId, process, cmdBuilder.toString()));
                        } else {
                            process.waitFor();
                        }
                    }
                    catch (IOException e) {
                        System.out.println(input + ": command not found");
                    }
                }
                else {
                    System.out.println(command + ": command not found");
                }
            }

            if (out != System.out) {
                out.close();
            }
            if (err != System.err) {
                err.close();
            }
        }
    }
}