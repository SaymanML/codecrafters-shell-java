import java.io.*;
import java.util.*;

public class Main {
    public static void main(String[] args) {
        Scanner sc = new Scanner(System.in);
        
        while (true) {
            System.out.print("$ ");
            System.out.flush();
            
            if (!sc.hasNextLine()) {
                break;
            }
            
            String rawIn = sc.nextLine().trim();
            if (rawIn.isEmpty()) {
                continue;
            }
            
            List<String> tokens = parseArgs(rawIn);
            if (tokens.isEmpty()) {
                continue;
            }
            
            String cmd = tokens.get(0);
            
            if (cmd.equals("exit")) {
                System.exit(0);
            } else if (cmd.equals("echo")) {
                StringBuilder sb = new StringBuilder();
                for (int i = 1; i < tokens.size(); i++) {
                    sb.append(tokens.get(i));
                    if (i < tokens.size() - 1) sb.append(" ");
                }
                System.out.println(sb.toString());
                continue;
            } else if (cmd.equals("type")) {
                if (tokens.size() > 1) {
                    String target = tokens.get(1);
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
                        ProcessBuilder pb = new ProcessBuilder(tokens);
                        pb.inheritIO();
                        Process p = pb.start();
                        p.waitFor();
                        continue;
                    } catch (Exception e) {
                        System.out.println(cmd + ": command not found");
                        continue;
                    }
                }
            }
            System.out.println(cmd + ": command not found");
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