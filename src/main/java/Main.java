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

    private static class ParsedCommand {
        List<String> args = new ArrayList<>();
        String redirectOutFile = null;
        String redirectErrFile = null;
        boolean appendOut = false;
        boolean appendErr = false;
    }

    private static List<Job> backgroundJobs = new ArrayList<>();

    public static String findExecutable(String command) {
        String pathEnv = System.getenv("PATH");
        if (pathEnv == null) return null;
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

    private static ParsedCommand parseCommand(List<String> rawTokens) {
        ParsedCommand cmd = new ParsedCommand();
        for (int i = 0; i < rawTokens.size(); i++) {
            String token = rawTokens.get(i);
            if (token.equals(">") || token.equals("1>")) {
                if (i + 1 < rawTokens.size()) {
                    cmd.redirectOutFile = rawTokens.get(i + 1);
                    cmd.appendOut = false;
                    i++;
                }
            } else if (token.equals(">>") || token.equals("1>>")) {
                if (i + 1 < rawTokens.size()) {
                    cmd.redirectOutFile = rawTokens.get(i + 1);
                    cmd.appendOut = true;
                    i++;
                }
            } else if (token.equals("2>")) {
                if (i + 1 < rawTokens.size()) {
                    cmd.redirectErrFile = rawTokens.get(i + 1);
                    cmd.appendErr = false;
                    i++;
                }
            } else if (token.equals("2>>")) {
                if (i + 1 < rawTokens.size()) {
                    cmd.redirectErrFile = rawTokens.get(i + 1);
                    cmd.appendErr = true;
                    i++;
                }
            } else {
                cmd.args.add(token);
            }
        }
        return cmd;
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

    private static boolean isBuiltin(String command) {
        return command.equals("exit") || command.equals("echo") || command.equals("pwd")
                || command.equals("cd") || command.equals("type") || command.equals("jobs");
    }

    private static void runBuiltin(ParsedCommand cmd, PrintStream out, PrintStream err) throws Exception {
        String command = cmd.args.get(0);
        if (command.equals("exit")) {
            System.exit(0);
        } else if (command.equals("echo")) {
            for (int i = 1; i < cmd.args.size(); i++) {
                if (i > 1) out.print(" ");
                out.print(cmd.args.get(i));
            }
            out.println();
        } else if (command.equals("pwd")) {
            out.println(currentDirectory.getCanonicalPath());
        } else if (command.equals("cd")) {
            if (cmd.args.size() > 1) {
                String dir = cmd.args.get(1);
                File newDirectory;

                if (dir.equals("~")) {
                    newDirectory = new File(System.getenv("HOME"));
                } else if (new File(dir).isAbsolute()) {
                    newDirectory = new File(dir);
                } else {
                    newDirectory = new File(currentDirectory, dir);
                }

                if (newDirectory.exists() && newDirectory.isDirectory()) {
                    currentDirectory = newDirectory.getCanonicalFile();
                } else {
                    System.out.println("cd: " + dir + ": No such file or directory");
                }
            }
        } else if (command.equals("type")) {
            if (cmd.args.size() > 1) {
                String targetCommand = cmd.args.get(1);
                if (isBuiltin(targetCommand)) {
                    out.println(targetCommand + " is a shell builtin");
                } else {
                    String executable = findExecutable(targetCommand);
                    if (executable != null) {
                        out.println(targetCommand + " is " + executable);
                    } else {
                        out.println(targetCommand + ": not found");
                    }
                }
            }
        } else if (command.equals("jobs")) {
            checkAndReapJobs(out, true);
        }
    }

    private static void configureProcessBuilder(ProcessBuilder pb, ParsedCommand cmd, boolean setInput, boolean setOutput) {
        if (setInput) {
            pb.redirectInput(ProcessBuilder.Redirect.INHERIT);
        }
        
        if (cmd.redirectErrFile != null) {
            File errFile = new File(cmd.redirectErrFile);
            if (!errFile.isAbsolute()) errFile = new File(currentDirectory, cmd.redirectErrFile);
            if (errFile.getParentFile() != null) errFile.getParentFile().mkdirs();
            pb.redirectError(cmd.appendErr ? ProcessBuilder.Redirect.appendTo(errFile) : ProcessBuilder.Redirect.to(errFile));
        } else {
            pb.redirectError(ProcessBuilder.Redirect.INHERIT);
        }

        if (setOutput) {
            if (cmd.redirectOutFile != null) {
                File outFile = new File(cmd.redirectOutFile);
                if (!outFile.isAbsolute()) outFile = new File(currentDirectory, cmd.redirectOutFile);
                if (outFile.getParentFile() != null) outFile.getParentFile().mkdirs();
                pb.redirectOutput(cmd.appendOut ? ProcessBuilder.Redirect.appendTo(outFile) : ProcessBuilder.Redirect.to(outFile));
            } else {
                pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
            }
        }
    }

    private static PrintStream getOutputStream(ParsedCommand cmd) throws IOException {
        if (cmd.redirectOutFile != null) {
            File outFile = new File(cmd.redirectOutFile);
            if (!outFile.isAbsolute()) outFile = new File(currentDirectory, cmd.redirectOutFile);
            if (outFile.getParentFile() != null) outFile.getParentFile().mkdirs();
            return new PrintStream(new FileOutputStream(outFile, cmd.appendOut));
        }
        return System.out;
    }

    private static PrintStream getErrorStream(ParsedCommand cmd) throws IOException {
        if (cmd.redirectErrFile != null) {
            File errFile = new File(cmd.redirectErrFile);
            if (!errFile.isAbsolute()) errFile = new File(currentDirectory, cmd.redirectErrFile);
            if (errFile.getParentFile() != null) errFile.getParentFile().mkdirs();
            return new PrintStream(new FileOutputStream(errFile, cmd.appendErr));
        }
        return System.err;
    }

    private static void addBackgroundJob(Process process, String cmdString) {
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
        backgroundJobs.add(insertIndex, new Job(jobId, process, cmdString));
    }

    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);

        while (true) {
            checkAndReapJobs(System.out, false);

            System.out.print("$ ");
            if (!scanner.hasNextLine()) break;
            String input = scanner.nextLine();

            List<String> rawTokens = parseInput(input);
            if (rawTokens.isEmpty()) continue;

            boolean isBackground = false;
            if (rawTokens.get(rawTokens.size() - 1).equals("&")) {
                isBackground = true;
                rawTokens.remove(rawTokens.size() - 1);
            }

            if (rawTokens.isEmpty()) continue;

            // --- 1. N-Stage Pipeline Splitter ---
            List<List<String>> pipeStages = new ArrayList<>();
            List<String> currentStage = new ArrayList<>();
            for (String token : rawTokens) {
                if (token.equals("|")) {
                    pipeStages.add(currentStage);
                    currentStage = new ArrayList<>();
                } else {
                    currentStage.add(token);
                }
            }
            pipeStages.add(currentStage);

            if (pipeStages.size() > 1) {
                // --- PIPELINE EXECUTION ---
                List<ParsedCommand> pipelineCmds = new ArrayList<>();
                for (List<String> stageTokens : pipeStages) {
                    pipelineCmds.add(parseCommand(stageTokens));
                }

                // Protect against trailing/leading pipes (e.g. "echo hello | ")
                boolean hasEmpty = false;
                for (ParsedCommand c : pipelineCmds) {
                    if (c.args.isEmpty()) hasEmpty = true;
                }
                if (hasEmpty) continue;

                boolean hasBuiltin = false;
                for (ParsedCommand c : pipelineCmds) {
                    if (isBuiltin(c.args.get(0))) {
                        hasBuiltin = true;
                        break;
                    }
                }

                if (!hasBuiltin) {
                    // Scenario A: ALL EXTERNAL COMMANDS (N-Stage Pipeline)
                    List<ProcessBuilder> pbs = new ArrayList<>();
                    boolean abort = false;
                    for (int i = 0; i < pipelineCmds.size(); i++) {
                        ParsedCommand cmd = pipelineCmds.get(i);
                        String exec = findExecutable(cmd.args.get(0));
                        if (exec == null) {
                            System.out.println(cmd.args.get(0) + ": command not found");
                            abort = true;
                            break;
                        }
                        ProcessBuilder pb = new ProcessBuilder(cmd.args).directory(currentDirectory);
                        boolean isFirst = (i == 0);
                        boolean isLast = (i == pipelineCmds.size() - 1);
                        
                        // Crucial OS logic: Do NOT overwrite input/output streams for intermediate processes
                        configureProcessBuilder(pb, cmd, isFirst, isLast);
                        pbs.add(pb);
                    }
                    if (abort) continue;

                    try {
                        List<Process> processes = ProcessBuilder.startPipeline(pbs);
                        Process lastProcess = processes.get(processes.size() - 1);

                        if (isBackground) {
                            StringBuilder sb = new StringBuilder();
                            for (int i = 0; i < pipelineCmds.size(); i++) {
                                sb.append(String.join(" ", pipelineCmds.get(i).args));
                                if (i < pipelineCmds.size() - 1) sb.append(" | ");
                            }
                            sb.append(" &");
                            addBackgroundJob(lastProcess, sb.toString());
                        } else {
                            // Only block the shell waiting for the final command in the chain
                            lastProcess.waitFor();
                            
                            // Reaping daemons to prevent zombie processes for hanging upstream commands (like tail -f)
                            for (int i = 0; i < processes.size() - 1; i++) {
                                Process p = processes.get(i);
                                Thread cleanup = new Thread(() -> { try { p.waitFor(); } catch (Exception e) {} });
                                cleanup.setDaemon(true);
                                cleanup.start();
                            }
                        }
                    } catch (IOException e) {
                        System.out.println("Error executing pipeline: " + e.getMessage());
                    }

                } else if (pipelineCmds.size() == 2) {
                    // Scenario B: 2-STAGE PIPELINE WITH BUILT-IN (Preserving logic from Stage #ny9)
                    ParsedCommand leftCmd = pipelineCmds.get(0);
                    ParsedCommand rightCmd = pipelineCmds.get(1);
                    boolean leftBuiltin = isBuiltin(leftCmd.args.get(0));
                    boolean rightBuiltin = isBuiltin(rightCmd.args.get(0));

                    try {
                        if (leftBuiltin && !rightBuiltin) {
                            String exec2 = findExecutable(rightCmd.args.get(0));
                            if (exec2 == null) { System.out.println(rightCmd.args.get(0) + ": command not found"); continue; }

                            ProcessBuilder pb2 = new ProcessBuilder(rightCmd.args).directory(currentDirectory);
                            configureProcessBuilder(pb2, rightCmd, false, true);
                            pb2.redirectInput(ProcessBuilder.Redirect.PIPE);

                            Process p2 = pb2.start();

                            PrintStream pipeOut = new PrintStream(p2.getOutputStream());
                            PrintStream leftErr = getErrorStream(leftCmd);

                            runBuiltin(leftCmd, pipeOut, leftErr);

                            pipeOut.close(); 
                            if (leftErr != System.err) leftErr.close();

                            if (isBackground) {
                                addBackgroundJob(p2, String.join(" ", leftCmd.args) + " | " + String.join(" ", rightCmd.args) + " &");
                            } else {
                                p2.waitFor();
                            }

                        } else if (!leftBuiltin && rightBuiltin) {
                            String exec1 = findExecutable(leftCmd.args.get(0));
                            if (exec1 == null) { System.out.println(leftCmd.args.get(0) + ": command not found"); continue; }

                            ProcessBuilder pb1 = new ProcessBuilder(leftCmd.args).directory(currentDirectory);
                            configureProcessBuilder(pb1, leftCmd, true, false);
                            pb1.redirectOutput(ProcessBuilder.Redirect.PIPE);

                            Process p1 = pb1.start();
                            p1.getInputStream().close(); 

                            PrintStream rightOut = getOutputStream(rightCmd);
                            PrintStream rightErr = getErrorStream(rightCmd);

                            runBuiltin(rightCmd, rightOut, rightErr);

                            if (rightOut != System.out) rightOut.close();
                            if (rightErr != System.err) rightErr.close();

                            if (isBackground) {
                                addBackgroundJob(p1, String.join(" ", leftCmd.args) + " | " + String.join(" ", rightCmd.args) + " &");
                            } else {
                                p1.waitFor();
                            }

                        } else {
                            PrintStream dummyOut = new PrintStream(new java.io.OutputStream() { public void write(int b) {} });
                            PrintStream leftErr = getErrorStream(leftCmd);
                            
                            runBuiltin(leftCmd, dummyOut, leftErr);
                            if (leftErr != System.err) leftErr.close();

                            PrintStream rightOut = getOutputStream(rightCmd);
                            PrintStream rightErr = getErrorStream(rightCmd);
                            
                            runBuiltin(rightCmd, rightOut, rightErr);
                            
                            if (rightOut != System.out) rightOut.close();
                            if (rightErr != System.err) rightErr.close();
                        }
                    } catch (Exception e) {
                        System.out.println("Error executing pipeline: " + e.getMessage());
                    }
                } else {
                    System.out.println("Multi-stage pipelines with built-ins are not supported.");
                }
                
                continue;
            }

            // --- SINGLE COMMAND EXECUTION ---
            ParsedCommand cmd = parseCommand(rawTokens);
            if (cmd.args.isEmpty()) continue;

            PrintStream out = getOutputStream(cmd);
            PrintStream err = getErrorStream(cmd);

            if (isBuiltin(cmd.args.get(0))) {
                runBuiltin(cmd, out, err);
            } else {
                String exec = findExecutable(cmd.args.get(0));
                if (exec == null) {
                    System.out.println(cmd.args.get(0) + ": command not found");
                } else {
                    ProcessBuilder pb = new ProcessBuilder(cmd.args).directory(currentDirectory);
                    configureProcessBuilder(pb, cmd, true, true);
                    
                    try {
                        Process process = pb.start();
                        if (isBackground) {
                            addBackgroundJob(process, String.join(" ", cmd.args) + " &");
                        } else {
                            process.waitFor();
                        }
                    } catch (IOException e) {
                        System.out.println("Error executing command: " + e.getMessage());
                    }
                }
            }

            if (out != System.out) out.close();
            if (err != System.err) err.close();
        }
    }
}