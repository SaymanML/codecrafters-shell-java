import java.io.*;
import java.util.*;
import java.nio.file.*;

public class Main {
    
    static class Job {
        int id;
        int pid;
        Process process;
        String command;
        String status;

        public Job(int id, int pid, Process process, String command, String status) {
            this.id = id;
            this.pid = pid;
            this.process = process;
            this.command = command;
            this.status = status;
        }
    }

    static List<Job> backgroundJobs = new ArrayList<>();

    public static void main(String[] args) {
        Scanner sc = new Scanner(System.in);

        Set<String> builtins = new HashSet<>(Arrays.asList("echo", "exit", "type", "pwd", "cd", "jobs"));
        
        // Track dir
        Path currentDir = Paths.get("").toAbsolutePath();

        while (true) {
            // Automatic reaping before each prompt
            Iterator<Job> autoIt = backgroundJobs.iterator();
            int currentNumJobs = backgroundJobs.size();
            int index = 0;
            
            while (autoIt.hasNext()) {
                Job job = autoIt.next();
                String marker = (index == currentNumJobs - 1) ? "+" : (index == currentNumJobs - 2) ? "-" : " ";
                
                if (!job.process.isAlive()) {
                    job.status = "Done";
                    String cmdStr = job.command;
                    // Remove the trailing ampersand for Done jobs
                    int lastAmp = cmdStr.lastIndexOf('&');
                    if (lastAmp != -1) {
                        cmdStr = cmdStr.substring(0, lastAmp).trim();
                    }
                    System.out.println(String.format("[%d]%s  %-24s%s", job.id, marker, job.status, cmdStr));
                    autoIt.remove(); // Reap the process
                }
                index++;
            }

            System.out.print("$ ");
            
            if (!sc.hasNextLine()) break;
            
            String input = sc.nextLine();
            if (input.trim().isEmpty()) continue;

            String[] rawCommands = input.split("\\|");
            
            if (rawCommands.length == 1) {
                List<String> tokens = parseCommand(rawCommands[0].trim());
                
                // Strip the background execution token if present
                if (!tokens.isEmpty() && tokens.get(tokens.size() - 1).equals("&")) {
                    tokens.remove(tokens.size() - 1);
                }
                
                List<String> cmdArgs = new ArrayList<>();
                String stdoutFile = null;
                boolean appendStdout = false;
                String stderrFile = null;
                boolean appendStderr = false;
                
                for (int i = 0; i < tokens.size(); i++) {
                    String token = tokens.get(i);
                    if (token.equals(">") || token.equals("1>")) {
                        if (i + 1 < tokens.size()) stdoutFile = tokens.get(++i);
                        appendStdout = false;
                    } else if (token.equals(">>") || token.equals("1>>")) {
                        if (i + 1 < tokens.size()) stdoutFile = tokens.get(++i);
                        appendStdout = true;
                    } else if (token.equals("2>")) {
                        if (i + 1 < tokens.size()) stderrFile = tokens.get(++i);
                        appendStderr = false;
                    } else if (token.equals("2>>")) {
                        if (i + 1 < tokens.size()) stderrFile = tokens.get(++i);
                        appendStderr = true;
                    } else {
                        cmdArgs.add(token);
                    }
                }

                if (cmdArgs.isEmpty()) continue;
                
                String command = cmdArgs.get(0);
                
                if (builtins.contains(command)) {
                    if (stdoutFile != null) ensureFile(stdoutFile, appendStdout);
                    if (stderrFile != null) ensureFile(stderrFile, appendStderr);

                    if (command.equals("exit")) {
                        int status = 0;
                        if (cmdArgs.size() > 1) {
                            try {
                                status = Integer.parseInt(cmdArgs.get(1));
                            } catch (NumberFormatException e) {
                            }
                        }
                        System.exit(status);
                    } else if (command.equals("echo")) {
                        String out = String.join(" ", cmdArgs.subList(1, cmdArgs.size()));
                        writeOutput(out, stdoutFile, appendStdout);
                    } else if (command.equals("pwd")) {
                        String out = currentDir.toString();
                        writeOutput(out, stdoutFile, appendStdout);
                    } else if (command.equals("cd")) {
                        if (cmdArgs.size() > 1) {
                            String dirArg = cmdArgs.get(1);
                            
                            // Expand tilde
                            if (dirArg.startsWith("~")) {
                                String home = System.getenv("HOME");
                                if (home != null) {
                                    dirArg = home + dirArg.substring(1);
                                }
                            }

                            // Resolve path
                            Path newDir = currentDir.resolve(dirArg).normalize();
                            
                            if (Files.isDirectory(newDir)) {
                                currentDir = newDir;
                            } else {
                                String errorMsg = "cd: " + cmdArgs.get(1) + ": No such file or directory";
                                if (stderrFile != null) {
                                    writeOutput(errorMsg, stderrFile, appendStderr);
                                } else {
                                    System.out.println(errorMsg);
                                }
                            }
                        }
                    } else if (command.equals("type")) {
                        if (cmdArgs.size() > 1) {
                            String targetCmd = cmdArgs.get(1);
                            String out;
                            if (builtins.contains(targetCmd)) {
                                out = targetCmd + " is a shell builtin";
                            } else {
                                String path = getExecutablePath(targetCmd);
                                if (path != null) {
                                    out = targetCmd + " is " + path;
                                } else {
                                    out = targetCmd + ": not found";
                                }
                            }
                            writeOutput(out, stdoutFile, appendStdout);
                        }
                    } else if (command.equals("jobs")) {
                        List<String> jobLines = new ArrayList<>();
                        Iterator<Job> iterator = backgroundJobs.iterator();
                        int numJobs = backgroundJobs.size();
                        int k = 0;
                        
                        while (iterator.hasNext()) {
                            Job job = iterator.next();
                            String marker = (k == numJobs - 1) ? "+" : (k == numJobs - 2) ? "-" : " ";
                            
                            // Check if the process has exited
                            if (!job.process.isAlive()) {
                                job.status = "Done";
                                String cmdStr = job.command;
                                // Remove the trailing ampersand for Done jobs
                                int lastAmp = cmdStr.lastIndexOf('&');
                                if (lastAmp != -1) {
                                    cmdStr = cmdStr.substring(0, lastAmp).trim();
                                }
                                jobLines.add(String.format("[%d]%s  %-24s%s", job.id, marker, job.status, cmdStr));
                                iterator.remove(); // Reap the process so it won't be shown again
                            } else {
                                jobLines.add(String.format("[%d]%s  %-24s%s", job.id, marker, job.status, job.command));
                            }
                            k++;
                        }
                        if (!jobLines.isEmpty()) {
                            writeOutput(String.join("\n", jobLines), stdoutFile, appendStdout);
                        }
                    }
                    continue;
                }
            }

            List<ProcessBuilder> builders = new ArrayList<>();
            boolean runInBackground = false;

            for (int j = 0; j < rawCommands.length; j++) {
                String rawCmd = rawCommands[j];
                List<String> tokens = parseCommand(rawCmd.trim());
                
                // Check if the very last token in the pipeline is '&'
                if (j == rawCommands.length - 1 && !tokens.isEmpty() && tokens.get(tokens.size() - 1).equals("&")) {
                    runInBackground = true;
                    tokens.remove(tokens.size() - 1);
                }
                
                List<String> finalArgs = new ArrayList<>();
                String stdoutFile = null;
                boolean appendStdout = false;
                String stderrFile = null;
                boolean appendStderr = false;
                
                for (int i = 0; i < tokens.size(); i++) {
                    String token = tokens.get(i);
                    if (token.equals(">") || token.equals("1>")) {
                        if (i + 1 < tokens.size()) stdoutFile = tokens.get(++i);
                        appendStdout = false;
                    } else if (token.equals(">>") || token.equals("1>>")) {
                        if (i + 1 < tokens.size()) stdoutFile = tokens.get(++i);
                        appendStdout = true;
                    } else if (token.equals("2>")) {
                        if (i + 1 < tokens.size()) stderrFile = tokens.get(++i);
                        appendStderr = false;
                    } else if (token.equals("2>>")) {
                        if (i + 1 < tokens.size()) stderrFile = tokens.get(++i);
                        appendStderr = true;
                    } else {
                        finalArgs.add(token);
                    }
                }

                if (finalArgs.isEmpty()) continue;

                ProcessBuilder pb = new ProcessBuilder(finalArgs);
                pb.directory(currentDir.toFile()); // Update dir
                
                // Inherit standard input for the very first command in the pipeline
                if (j == 0) {
                    pb.redirectInput(ProcessBuilder.Redirect.INHERIT);
                }
                
                if (stdoutFile != null) {
                    File file = new File(stdoutFile);
                    pb.redirectOutput(appendStdout ? ProcessBuilder.Redirect.appendTo(file) : ProcessBuilder.Redirect.to(file));
                } else if (j == rawCommands.length - 1) {
                    // Inherit standard output for the last command in the pipeline (or the only command)
                    pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                }
                
                if (stderrFile != null) {
                    File file = new File(stderrFile);
                    pb.redirectError(appendStderr ? ProcessBuilder.Redirect.appendTo(file) : ProcessBuilder.Redirect.to(file));
                } else {
                    pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                }
                
                builders.add(pb);
            }

            if (builders.isEmpty()) continue;

            try {
                Process lastProcess;
                
                if (builders.size() == 1) {
                    lastProcess = builders.get(0).start();
                } else {
                    List<Process> processes = ProcessBuilder.startPipeline(builders);
                    lastProcess = processes.get(processes.size() - 1);
                }
                
                // If the command is a background job, print its PID and don't block
                if (runInBackground) {
                    int maxId = 0;
                    for (Job j : backgroundJobs) {
                        if (j.id > maxId) maxId = j.id;
                    }
                    int jobId = maxId + 1; // Recycling Job Numbers Logic
                    
                    backgroundJobs.add(new Job(jobId, (int)lastProcess.pid(), lastProcess, input.trim(), "Running"));
                    System.out.println("[" + jobId + "] " + lastProcess.pid());
                } else {
                    // Since stdout/stderr are now inherited, we no longer need to manually read from streams
                    lastProcess.waitFor();
                }
                
            } catch (Exception e) {
                List<String> errArgs = parseCommand(rawCommands[0].trim());
                if (!errArgs.isEmpty()) {
                    if (errArgs.get(errArgs.size() - 1).equals("&")) {
                        errArgs.remove(errArgs.size() - 1);
                    }
                    if (!errArgs.isEmpty()) {
                        System.out.println(errArgs.get(0) + ": command not found");
                    }
                }
            }
        }
        
        sc.close();
    }

    private static void ensureFile(String path, boolean append) {
        try {
            File f = new File(path);
            if (f.getParentFile() != null) {
                f.getParentFile().mkdirs();
            }
            new FileOutputStream(f, append).close();
        } catch (Exception e) {}
    }

    private static void writeOutput(String out, String file, boolean append) {
        if (file != null) {
            try {
                Files.write(Paths.get(file), (out + "\n").getBytes(), 
                    StandardOpenOption.CREATE, 
                    append ? StandardOpenOption.APPEND : StandardOpenOption.TRUNCATE_EXISTING);
            } catch (Exception e) {}
        } else {
            System.out.println(out);
        }
    }

    private static List<String> parseCommand(String cmd) {
        List<String> tokens = new ArrayList<>();
        StringBuilder sb = new StringBuilder();
        boolean inSingle = false;
        boolean inDouble = false;
        boolean inToken = false;

        for (int i = 0; i < cmd.length(); i++) {
            char c = cmd.charAt(i);

            if (c == '\\') {
                if (inSingle) {
                    // Literal chars
                    sb.append(c);
                    inToken = true;
                } else if (inDouble) {
                    // Escape chars
                    if (i + 1 < cmd.length()) {
                        char next = cmd.charAt(i + 1);
                        if (next == '\\' || next == '"' || next == '$' || next == '`' || next == '\n') {
                            sb.append(next);
                            i++; // Skip char
                        } else {
                            sb.append(c); // Literal char
                        }
                    } else {
                        sb.append(c);
                    }
                    inToken = true;
                } else {
                    // Unquoted escape
                    if (i + 1 < cmd.length()) {
                        sb.append(cmd.charAt(i + 1));
                        i++; // Skip char
                        inToken = true;
                    }
                }
            } else if (c == '\'' && !inDouble) {
                inSingle = !inSingle;
                inToken = true;
            } else if (c == '"' && !inSingle) {
                inDouble = !inDouble;
                inToken = true;
            } else if (c == ' ' && !inSingle && !inDouble) {
                if (inToken) {
                    tokens.add(sb.toString());
                    sb.setLength(0);
                    inToken = false;
                }
            } else {
                sb.append(c);
                inToken = true;
            }
        }
        
        if (inToken) {
            tokens.add(sb.toString());
        }
        
        return tokens;
    }

    private static String getExecutablePath(String cmd) {
        String pathEnv = System.getenv("PATH");
        if (pathEnv != null) {
            String[] paths = pathEnv.split(File.pathSeparator);
            for (String path : paths) {
                File file = new File(path, cmd);
                if (file.exists() && file.canExecute()) {
                    return file.getAbsolutePath();
                }
            }
        }
        return null;
    }
}