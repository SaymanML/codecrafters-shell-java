import java.io.*;
import java.util.*;

public class Main {
    private static final List<String> BUILTINS = Arrays.asList("echo", "exit", "type");

    public static void main(String[] args) {
        while (true) {
            System.out.print("$ ");
            System.out.flush();
            
            String rawIn = readLineWithTabComplete();
            if (rawIn == null) {
                break;
            }
            rawIn = rawIn.trim();
            if (rawIn.isEmpty()) {
                continue;
            }
            
            List<String> tokens = parseArgs(rawIn);
            if (tokens.isEmpty()) {
                continue;
            }

            int pipeIdx = -1;
            for (int i = 0; i < tokens.size(); i++) {
                if (tokens.get(i).equals("|")) {
                    pipeIdx = i;
                    break;
                }
            }

            if (pipeIdx != -1) {
                List<String> leftTokens = tokens.subList(0, pipeIdx);
                List<String> rightTokens = tokens.subList(pipeIdx + 1, tokens.size());
                
                if (!leftTokens.isEmpty() && !rightTokens.isEmpty()) {
                    try {
                        ProcessBuilder pb1 = new ProcessBuilder(leftTokens);
                        ProcessBuilder pb2 = new ProcessBuilder(rightTokens);
                        
                        pb1.redirectInput(ProcessBuilder.Redirect.INHERIT);
                        pb1.redirectError(ProcessBuilder.Redirect.INHERIT);
                        
                        pb2.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                        pb2.redirectError(ProcessBuilder.Redirect.INHERIT);
                        
                        List<Process> pipeline = ProcessBuilder.startPipeline(Arrays.asList(pb1, pb2));
                        for (Process p : pipeline) {
                            p.waitFor();
                        }
                    } catch (Exception e) {
                        System.out.println("Pipeline execution failed");
                    }
                    continue;
                }
            }
            
            String redFile = null;
            String errFile = null;
            int redIdx = -1;
            int errIdx = -1;
            boolean appendMode = false;
            boolean errAppendMode = false;
            
            for (int i = 0; i < tokens.size(); i++) {
                String t = tokens.get(i);
                if (t.equals(">>") || t.equals("1>>")) {
                    if (i + 1 < tokens.size()) {
                        redFile = tokens.get(i + 1);
                        redIdx = i;
                        appendMode = true;
                        break;
                    }
                } else if (t.equals(">") || t.equals("1>")) {
                    if (i + 1 < tokens.size()) {
                        redFile = tokens.get(i + 1);
                        redIdx = i;
                        appendMode = false;
                        break;
                    }
                } else if (t.equals("2>>")) {
                    if (i + 1 < tokens.size()) {
                        errFile = tokens.get(i + 1);
                        errIdx = i;
                        errAppendMode = true;
                        break;
                    }
                } else if (t.equals("2>")) {
                    if (i + 1 < tokens.size()) {
                        errFile = tokens.get(i + 1);
                        errIdx = i;
                        errAppendMode = false;
                        break;
                    }
                }
            }
            
            List<String> cmdArgs = new ArrayList<>(tokens);
            if (redIdx != -1) {
                cmdArgs.remove(redIdx + 1);
                cmdArgs.remove(redIdx);
            } else if (errIdx != -1) {
                cmdArgs.remove(errIdx + 1);
                cmdArgs.remove(errIdx);
            }
            
            String cmd = cmdArgs.get(0);
            PrintStream origOut = System.out;
            PrintStream fileOut = null;
            
            if (redFile != null) {
                try {
                    File f = new File(redFile);
                    if (f.getParentFile() != null) {
                        f.getParentFile().mkdirs();
                    }
                    fileOut = new PrintStream(new FileOutputStream(f, appendMode));
                } catch (Exception e) {
                    continue;
                }
            }
            
            if (errFile != null) {
                try {
                    File f = new File(errFile);
                    if (f.getParentFile() != null) {
                        f.getParentFile().mkdirs();
                    }
                    FileOutputStream fos = new FileOutputStream(f, errAppendMode);
                    fos.close();
                } catch (Exception e) {}
            }
            
            if (cmd.equals("exit")) {
                if (fileOut != null) fileOut.close();
                System.exit(0);
            } else if (cmd.equals("echo")) {
                if (fileOut != null) System.setOut(fileOut);
                StringBuilder sb = new StringBuilder();
                for (int i = 1; i < cmdArgs.size(); i++) {
                    sb.append(cmdArgs.get(i));
                    if (i < cmdArgs.size() - 1) sb.append(" ");
                }
                System.out.println(sb.toString());
                System.setOut(origOut);
                if (fileOut != null) fileOut.close();
                continue;
            } else if (cmd.equals("type")) {
                if (fileOut != null) System.setOut(fileOut);
                if (cmdArgs.size() > 1) {
                    String target = cmdArgs.get(1);
                    if (target.equals("exit") || target.equals("echo") || target.equals("type")) {
                        System.out.println(target + " is a shell builtin");
                    } else {
                        String envPath = System.getenv("PATH");
                        boolean found = false;
                        if (envPath != null) {
                            String[] dirs = envPath.split(File.pathSeparator);
                            for (String dir : dirs) {
                                File f = new File(dir, target);
                                if (f.exists() && f.canExecute()) {
                                    System.out.println(target + " is " + f.getAbsolutePath());
                                    found = true;
                                    break;
                                }
                            }
                        }
                        if (!found) {
                            System.out.println(target + ": not found");
                        }
                    }
                } else {
                    System.out.println("type: missing operand");
                }
                System.setOut(origOut);
                if (fileOut != null) fileOut.close();
                continue;
            } else {
                String envPath = System.getenv("PATH");
                File exeFile = null;
                if (envPath != null) {
                    String[] dirs = envPath.split(File.pathSeparator);
                    for (String dir : dirs) {
                        File f = new File(dir, cmd);
                        if (f.exists() && f.canExecute()) {
                            exeFile = f;
                            break;
                        }
                    }
                }
                if (exeFile != null) {
                    try {
                        ProcessBuilder pb = new ProcessBuilder(cmdArgs);
                        if (redFile != null) {
                            File targetF = new File(redFile);
                            if (targetF.getParentFile() != null) {
                                targetF.getParentFile().mkdirs();
                            }
                            if (appendMode) {
                                pb.redirectOutput(ProcessBuilder.Redirect.appendTo(targetF));
                            } else {
                                pb.redirectOutput(targetF);
                            }
                            pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                            pb.redirectInput(ProcessBuilder.Redirect.INHERIT);
                        } else if (errFile != null) {
                            File targetErrF = new File(errFile);
                            if (targetErrF.getParentFile() != null) {
                                targetErrF.getParentFile().mkdirs();
                            }
                            if (errAppendMode) {
                                pb.redirectError(ProcessBuilder.Redirect.appendTo(targetErrF));
                            } else {
                                pb.redirectError(targetErrF);
                            }
                            pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                            pb.redirectInput(ProcessBuilder.Redirect.INHERIT);
                        } else {
                            pb.inheritIO();
                        }
                        Process p = pb.start();
                        p.waitFor();
                        if (fileOut != null) fileOut.close();
                        continue;
                    } catch (Exception e) {
                        System.out.println(cmd + ": command not found");
                        if (fileOut != null) fileOut.close();
                        continue;
                    }
                }
            }
            if (fileOut != null) fileOut.close();
            System.out.println(cmd + ": command not found");
        }
    }

    private static boolean enableRawMode() {
        // Safe check: If there's no true interactive console (e.g. standard piped test environments),
        // we explicitly refuse raw mode to prevent leaking manual echoes to standard output.
        if (System.console() == null) {
            return false;
        }
        
        try {
            ProcessBuilder pb = new ProcessBuilder("sh", "-c", "stty raw -echo");
            pb.inheritIO();
            return pb.start().waitFor() == 0;
        } catch (Exception e) {
            return false;
        }
    }

    private static void disableRawMode() {
        try {
            ProcessBuilder pb = new ProcessBuilder("sh", "-c", "stty sane");
            pb.inheritIO();
            pb.start().waitFor();
        } catch (Exception e) {}
    }

    private static String readLineWithTabComplete() {
        boolean isRaw = enableRawMode();
        try {
            StringBuilder sb = new StringBuilder();
            while (true) {
                int c = System.in.read();
                if (c == -1 || c == 4) { 
                    if (sb.length() == 0) return null;
                    if (isRaw) {
                        System.out.print("\r\n");
                        System.out.flush();
                    }
                    return sb.toString();
                }
                
                if (isRaw && c == '\t') { 
                    String inputSoFar = sb.toString();
                    if (!inputSoFar.contains(" ") && !inputSoFar.isEmpty()) {
                        String match = null;
                        for (String builtin : BUILTINS) {
                            if (builtin.startsWith(inputSoFar)) {
                                match = builtin;
                                break;
                            }
                        }
                        if (match != null) {
                            String missingPart = match.substring(inputSoFar.length()) + " ";
                            sb.append(missingPart);
                            System.out.print(missingPart);
                            System.out.flush();
                        } else {
                            System.out.print("\u0007");
                            System.out.flush();
                        }
                    } else {
                        System.out.print("\u0007");
                        System.out.flush();
                    }
                } else if (c == '\n') { 
                    if (isRaw) {
                        System.out.print("\r\n");
                        System.out.flush();
                    }
                    break;
                } else if (c == '\r') {
                    if (isRaw) {
                        System.out.print("\r\n");
                        System.out.flush();
                        break;
                    }
                } else if (isRaw && (c == 127 || c == 8)) { 
                    if (sb.length() > 0) {
                        sb.setLength(sb.length() - 1);
                        System.out.print("\b \b");
                        System.out.flush();
                    }
                } else if (!isRaw && (c == 127 || c == 8)) { 
                    if (sb.length() > 0) {
                        sb.setLength(sb.length() - 1);
                    }
                } else {
                    sb.append((char) c);
                    if (isRaw) {
                        System.out.print((char) c);
                        System.out.flush();
                    }
                }
            }
            return sb.toString();
        } catch (Exception e) {
            return null;
        } finally {
            if (isRaw) {
                disableRawMode();
            }
        }
    }

    private static List<String> parseArgs(String raw) {
        List<String> res = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean inSq = false;
        boolean inDq = false;
        boolean content = false;

        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            
            if (inSq) {
                if (c == '\'') {
                    inSq = false;
                } else {
                    cur.append(c);
                    content = true;
                }
            } else if (inDq) {
                if (c == '"') {
                    inDq = false;
                } else if (c == '\\' && i + 1 < raw.length()) {
                    char next = raw.charAt(i + 1);
                    if (next == '"' || next == '\\' || next == '$') {
                        cur.append(next);
                        i++;
                    } else {
                        cur.append(c);
                    }
                    content = true;
                } else {
                    cur.append(c);
                    content = true;
                }
            } else {
                if (c == '\\') {
                    if (i + 1 < raw.length()) {
                        cur.append(raw.charAt(++i));
                        content = true;
                    }
                } else if (c == '\'') {
                    inSq = true;
                    content = true;
                } else if (c == '"') {
                    inDq = true;
                    content = true;
                } else if (Character.isWhitespace(c)) {
                    if (content) {
                        res.add(cur.toString());
                        cur.setLength(0);
                        content = false;
                    }
                } else {
                    cur.append(c);
                    content = true;
                }
            }
        }
        if (content) {
            res.add(cur.toString());
        }
        return res;
    }
}