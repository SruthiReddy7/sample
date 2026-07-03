import java.util.*;
import java.util.regex.*;

public class ZenLangFullCompiler {

    // ─────────────────────────────────────────────
    // TOKEN
    // ─────────────────────────────────────────────
    static class Token {
        String type, value;
        int line;
        Token(String t, String v, int l) { type = t; value = v; line = l; }
        public String toString() { return "(" + type + ", " + value + ")"; }
    }

    // ─────────────────────────────────────────────
    // AST NODES
    // ─────────────────────────────────────────────
    static abstract class ASTNode {}

    static class ProgramNode extends ASTNode {
        List<ASTNode> statements;
        ProgramNode(List<ASTNode> s) { statements = s; }
        String repr(int indent) {
            StringBuilder sb = new StringBuilder("  ".repeat(indent) + "Program\n");
            for (ASTNode s : statements) sb.append(ZenLangFullCompiler.repr(s, indent + 1)).append("\n");
            return sb.toString().stripTrailing();
        }
    }

    static class VarDeclNode extends ASTNode {
        String name; ASTNode expr;
        VarDeclNode(String n, ASTNode e) { name = n; expr = e; }
    }

    static class AssignNode extends ASTNode {
        String name; ASTNode expr;
        AssignNode(String n, ASTNode e) { name = n; expr = e; }
    }

    static class DisplayNode extends ASTNode {
        ASTNode expr;
        DisplayNode(ASTNode e) { expr = e; }
    }

    static class CheckNode extends ASTNode {
        ASTNode condition;
        List<ASTNode> thenBlock, elseBlock;
        CheckNode(ASTNode c, List<ASTNode> t, List<ASTNode> e) {
            condition = c; thenBlock = t; elseBlock = e;
        }
    }

    static class RepeatNode extends ASTNode {
        ASTNode condition;
        List<ASTNode> body;
        RepeatNode(ASTNode c, List<ASTNode> b) { condition = c; body = b; }
    }

    static class BinOpNode extends ASTNode {
        String op; ASTNode left, right;
        BinOpNode(String op, ASTNode l, ASTNode r) { this.op = op; left = l; right = r; }
    }

    static class NumberNode extends ASTNode {
        double value;
        NumberNode(double v) { value = v; }
    }

    static class IdentNode extends ASTNode {
        String name;
        IdentNode(String n) { name = n; }
    }

    // ─────────────────────────────────────────────
    // PHASE 1 — LEXICAL ANALYSIS
    // ─────────────────────────────────────────────
    static final Set<String> KEYWORDS = new HashSet<>(Arrays.asList(
        "make", "display", "check", "start", "stop", "otherwise", "repeat"
    ));

    static List<Token> tokenize(String source) {
        List<Token> tokens = new ArrayList<>();
        int i = 0, line = 1;

        while (i < source.length()) {
            char ch = source.charAt(i);

            // skip whitespace
            if (ch == ' ' || ch == '\t' || ch == '\r') { i++; continue; }
            if (ch == '\n') { line++; i++; continue; }

            // comment
            if (ch == '#') {
                while (i < source.length() && source.charAt(i) != '\n') i++;
                continue;
            }

            // number
            if (Character.isDigit(ch)) {
                StringBuilder sb = new StringBuilder();
                while (i < source.length() && (Character.isDigit(source.charAt(i)) || source.charAt(i) == '.'))
                    sb.append(source.charAt(i++));
                tokens.add(new Token("NUMBER", sb.toString(), line));
                continue;
            }

            // identifier / keyword
            if (Character.isLetter(ch) || ch == '_') {
                StringBuilder sb = new StringBuilder();
                while (i < source.length() && (Character.isLetterOrDigit(source.charAt(i)) || source.charAt(i) == '_'))
                    sb.append(source.charAt(i++));
                String word = sb.toString();
                tokens.add(new Token(KEYWORDS.contains(word) ? "KEYWORD" : "IDENTIFIER", word, line));
                continue;
            }

            // two-char operators
            if (i + 1 < source.length()) {
                String two = "" + ch + source.charAt(i + 1);
                if (two.equals("<=") || two.equals(">=") || two.equals("==") || two.equals("!=")) {
                    tokens.add(new Token("OPERATOR", two, line));
                    i += 2; continue;
                }
            }

            // single-char operators / symbols
            if ("=+-*/()<>".indexOf(ch) >= 0) {
                tokens.add(new Token(
                    (ch == '(' || ch == ')') ? "SYMBOL" : "OPERATOR",
                    String.valueOf(ch), line));
                i++; continue;
            }

            throw new RuntimeException("Invalid character '" + ch + "' on line " + line);
        }
        return tokens;
    }

    static void printTokens(List<Token> tokens) {
        System.out.println("\n--- TOKENS ---");
        System.out.printf("%-15s %-15s %s%n", "TOKEN TYPE", "VALUE", "LINE");
        System.out.println("-".repeat(35));
        for (Token t : tokens)
            System.out.printf("%-15s %-15s %d%n", t.type, t.value, t.line);
    }

    // ─────────────────────────────────────────────
    // PHASE 2 — SYNTAX ANALYSIS (Recursive Descent)
    // ─────────────────────────────────────────────
    static List<Token> toks;
    static int pos;

    static Token peek() { return pos < toks.size() ? toks.get(pos) : null; }

    static Token consume(String kind, String value) {
        Token t = peek();
        if (t == null) throw new RuntimeException("Unexpected end of input");
        if (kind != null && !t.type.equals(kind))
            throw new RuntimeException("Expected type " + kind + " but got " + t.type + " ('" + t.value + "') on line " + t.line);
        if (value != null && !t.value.equals(value))
            throw new RuntimeException("Expected '" + value + "' but got '" + t.value + "' on line " + t.line);
        pos++;
        return t;
    }

    static ProgramNode parse(List<Token> tokens) {
        toks = tokens; pos = 0;
        List<ASTNode> stmts = new ArrayList<>();
        while (peek() != null) stmts.add(parseStatement());
        return new ProgramNode(stmts);
    }

    static List<ASTNode> parseBlock() {
        consume("KEYWORD", "start");
        List<ASTNode> stmts = new ArrayList<>();
        while (!(peek() != null && peek().type.equals("KEYWORD") && peek().value.equals("stop"))) {
            if (peek() == null) throw new RuntimeException("Unclosed 'start' block — missing 'stop'");
            stmts.add(parseStatement());
        }
        consume("KEYWORD", "stop");
        return stmts;
    }

    static ASTNode parseStatement() {
        Token t = peek();
        if (t == null) throw new RuntimeException("Unexpected end of input");
        if (t.type.equals("KEYWORD")) {
            switch (t.value) {
                case "make":      return parseVarDecl();
                case "display":   return parseDisplay();
                case "check":     return parseCheck();
                case "repeat":    return parseRepeat();
            }
        }
        // assignment: ident = expr
        if (t.type.equals("IDENTIFIER")) {
            Token next = pos + 1 < toks.size() ? toks.get(pos + 1) : null;
            if (next != null && next.type.equals("OPERATOR") && next.value.equals("=")) {
                String name = consume("IDENTIFIER", null).value;
                consume("OPERATOR", "=");
                ASTNode expr = parseExpr();
                return new AssignNode(name, expr);
            }
        }
        throw new RuntimeException("Unexpected token '" + t.value + "' on line " + t.line);
    }

    static ASTNode parseVarDecl() {
        consume("KEYWORD", "make");
        String name = consume("IDENTIFIER", null).value;
        consume("OPERATOR", "=");
        return new VarDeclNode(name, parseExpr());
    }

    static ASTNode parseDisplay() {
        consume("KEYWORD", "display");
        return new DisplayNode(parseExpr());
    }

    static ASTNode parseCheck() {
        consume("KEYWORD", "check");
        ASTNode cond = parseExpr();
        List<ASTNode> thenBlock = parseBlock();
        List<ASTNode> elseBlock = null;
        if (peek() != null && peek().type.equals("KEYWORD") && peek().value.equals("otherwise")) {
            consume("KEYWORD", "otherwise");
            elseBlock = parseBlock();
        }
        return new CheckNode(cond, thenBlock, elseBlock);
    }

    static ASTNode parseRepeat() {
        consume("KEYWORD", "repeat");
        ASTNode cond = parseExpr();
        List<ASTNode> body = parseBlock();
        return new RepeatNode(cond, body);
    }

    static ASTNode parseExpr()         { return parseRelational(); }

    static ASTNode parseRelational() {
        ASTNode left = parseAdditive();
        Token t = peek();
        if (t != null && t.type.equals("OPERATOR") &&
            (t.value.equals("<") || t.value.equals(">") || t.value.equals("==") ||
             t.value.equals("!=") || t.value.equals("<=") || t.value.equals(">="))) {
            String op = consume(null, null).value;
            return new BinOpNode(op, left, parseAdditive());
        }
        return left;
    }

    static ASTNode parseAdditive() {
        ASTNode left = parseMultiplicative();
        while (peek() != null && peek().type.equals("OPERATOR") &&
               (peek().value.equals("+") || peek().value.equals("-"))) {
            String op = consume(null, null).value;
            left = new BinOpNode(op, left, parseMultiplicative());
        }
        return left;
    }

    static ASTNode parseMultiplicative() {
        ASTNode left = parsePrimary();
        while (peek() != null && peek().type.equals("OPERATOR") &&
               (peek().value.equals("*") || peek().value.equals("/"))) {
            String op = consume(null, null).value;
            left = new BinOpNode(op, left, parsePrimary());
        }
        return left;
    }

    static ASTNode parsePrimary() {
        Token t = peek();
        if (t == null) throw new RuntimeException("Unexpected end of expression");
        if (t.type.equals("SYMBOL") && t.value.equals("(")) {
            consume("SYMBOL", "(");
            ASTNode e = parseExpr();
            consume("SYMBOL", ")");
            return e;
        }
        if (t.type.equals("NUMBER")) {
            consume(null, null);
            double v = Double.parseDouble(t.value);
            return new NumberNode(v);
        }
        if (t.type.equals("IDENTIFIER")) {
            consume(null, null);
            return new IdentNode(t.value);
        }
        throw new RuntimeException("Unexpected token '" + t.value + "' on line " + t.line);
    }

    // AST pretty-print helper
    static String repr(ASTNode node, int indent) {
        String pad = "  ".repeat(indent);
        if (node instanceof ProgramNode) {
            ProgramNode p = (ProgramNode) node;
            StringBuilder sb = new StringBuilder(pad + "Program\n");
            for (ASTNode s : p.statements) sb.append(repr(s, indent + 1)).append("\n");
            return sb.toString().stripTrailing();
        }
        if (node instanceof VarDeclNode) {
            VarDeclNode v = (VarDeclNode) node;
            return pad + "VarDecl(" + v.name + ")\n" + repr(v.expr, indent + 1);
        }
        if (node instanceof AssignNode) {
            AssignNode a = (AssignNode) node;
            return pad + "Assign(" + a.name + ")\n" + repr(a.expr, indent + 1);
        }
        if (node instanceof DisplayNode) {
            return pad + "Display\n" + repr(((DisplayNode) node).expr, indent + 1);
        }
        if (node instanceof CheckNode) {
            CheckNode c = (CheckNode) node;
            StringBuilder sb = new StringBuilder();
            sb.append(pad).append("Check\n");
            sb.append(pad).append("  Condition:\n").append(repr(c.condition, indent + 2)).append("\n");
            sb.append(pad).append("  Then:\n");
            for (ASTNode s : c.thenBlock) sb.append(repr(s, indent + 2)).append("\n");
            sb.append(pad).append("  Else:\n");
            if (c.elseBlock != null)
                for (ASTNode s : c.elseBlock) sb.append(repr(s, indent + 2)).append("\n");
            else sb.append(pad).append("    (none)\n");
            return sb.toString().stripTrailing();
        }
        if (node instanceof RepeatNode) {
            RepeatNode r = (RepeatNode) node;
            StringBuilder sb = new StringBuilder();
            sb.append(pad).append("Repeat\n");
            sb.append(pad).append("  Condition:\n").append(repr(r.condition, indent + 2)).append("\n");
            sb.append(pad).append("  Body:\n");
            for (ASTNode s : r.body) sb.append(repr(s, indent + 2)).append("\n");
            return sb.toString().stripTrailing();
        }
        if (node instanceof BinOpNode) {
            BinOpNode b = (BinOpNode) node;
            return pad + "BinOp(" + b.op + ")\n" + repr(b.left, indent + 1) + "\n" + repr(b.right, indent + 1);
        }
        if (node instanceof NumberNode) {
            double v = ((NumberNode) node).value;
            return pad + "Number(" + (v == (int) v ? String.valueOf((int) v) : String.valueOf(v)) + ")";
        }
        if (node instanceof IdentNode) return pad + "Ident(" + ((IdentNode) node).name + ")";
        return pad + "Unknown";
    }

    // ─────────────────────────────────────────────
    // PHASE 3 — SEMANTIC ANALYSIS
    // ─────────────────────────────────────────────
    static Map<String, String> symbolTable = new LinkedHashMap<>();
    static List<String> semErrors   = new ArrayList<>();
    static List<String> semWarnings = new ArrayList<>();

    static void analyze(ASTNode node) {
        if (node instanceof ProgramNode)
            for (ASTNode s : ((ProgramNode) node).statements) analyze(s);
        else if (node instanceof VarDeclNode) {
            VarDeclNode v = (VarDeclNode) node;
            if (symbolTable.containsKey(v.name))
                semWarnings.add("Warning: Variable \"" + v.name + "\" redeclared (shadowing previous value)");
            analyze(v.expr);
            checkDivZero(v.expr);
            symbolTable.put(v.name, isFloatExpr(v.expr) ? "float" : "int");
        }
        else if (node instanceof AssignNode) {
            AssignNode a = (AssignNode) node;
            if (!symbolTable.containsKey(a.name))
                semErrors.add("Error: Variable \"" + a.name + "\" assigned before declaration (use 'make' first)");
            analyze(a.expr);
        }
        else if (node instanceof DisplayNode) analyze(((DisplayNode) node).expr);
        else if (node instanceof CheckNode) {
            CheckNode c = (CheckNode) node;
            analyze(c.condition);
            for (ASTNode s : c.thenBlock) analyze(s);
            if (c.elseBlock != null) for (ASTNode s : c.elseBlock) analyze(s);
        }
        else if (node instanceof RepeatNode) {
            RepeatNode r = (RepeatNode) node;
            analyze(r.condition);
            for (ASTNode s : r.body) analyze(s);
        }
        else if (node instanceof BinOpNode) {
            BinOpNode b = (BinOpNode) node;
            analyze(b.left); analyze(b.right);
        }
        else if (node instanceof IdentNode) {
            String name = ((IdentNode) node).name;
            if (!symbolTable.containsKey(name))
                semErrors.add("Error: Variable \"" + name + "\" used before declaration");
        }
    }

    static void checkDivZero(ASTNode node) {
        if (node instanceof BinOpNode) {
            BinOpNode b = (BinOpNode) node;
            if (b.op.equals("/") && b.right instanceof NumberNode && ((NumberNode) b.right).value == 0)
                semErrors.add("Error: Division by zero detected in constant expression");
            checkDivZero(b.left); checkDivZero(b.right);
        }
    }

    static boolean isFloatExpr(ASTNode node) {
        if (node instanceof NumberNode) return ((NumberNode) node).value != (int)((NumberNode) node).value;
        if (node instanceof BinOpNode) return isFloatExpr(((BinOpNode) node).left) || isFloatExpr(((BinOpNode) node).right);
        return false;
    }

    // ─────────────────────────────────────────────
    // PHASE 4 — THREE-ADDRESS CODE GENERATION
    // ─────────────────────────────────────────────
    static List<String> tac       = new ArrayList<>();
    static int tempCount  = 0;
    static int labelCount = 0;

    static String newTemp()  { return "t" + (++tempCount); }
    static String newLabel() { return "L" + (++labelCount); }
    static void emit(String instr) { tac.add(instr); }

    static void generateTAC(ASTNode node) {
        if (node instanceof ProgramNode)
            for (ASTNode s : ((ProgramNode) node).statements) generateTAC(s);
        else if (node instanceof VarDeclNode) {
            String res = genExpr(((VarDeclNode) node).expr);
            emit(((VarDeclNode) node).name + " = " + res);
        }
        else if (node instanceof AssignNode) {
            String res = genExpr(((AssignNode) node).expr);
            emit(((AssignNode) node).name + " = " + res);
        }
        else if (node instanceof DisplayNode) {
            emit("PRINT " + genExpr(((DisplayNode) node).expr));
        }
        else if (node instanceof CheckNode) {
            CheckNode c = (CheckNode) node;
            String cond    = genExpr(c.condition);
            String elseLbl = newLabel();
            String endLbl  = newLabel();
            emit("JZ " + cond + " " + elseLbl);
            for (ASTNode s : c.thenBlock) generateTAC(s);
            emit("JMP " + endLbl);
            emit("LABEL " + elseLbl);
            if (c.elseBlock != null) for (ASTNode s : c.elseBlock) generateTAC(s);
            emit("LABEL " + endLbl);
        }
        else if (node instanceof RepeatNode) {
            RepeatNode r     = (RepeatNode) node;
            String startLbl  = newLabel();
            String endLbl    = newLabel();
            emit("LABEL " + startLbl);
            String cond = genExpr(r.condition);
            emit("JZ " + cond + " " + endLbl);
            for (ASTNode s : r.body) generateTAC(s);
            emit("JMP " + startLbl);
            emit("LABEL " + endLbl);
        }
    }

    static String genExpr(ASTNode node) {
        if (node instanceof NumberNode) {
            double v = ((NumberNode) node).value;
            return v == (int) v ? String.valueOf((int) v) : String.valueOf(v);
        }
        if (node instanceof IdentNode) return ((IdentNode) node).name;
        if (node instanceof BinOpNode) {
            BinOpNode b = (BinOpNode) node;
            String left  = genExpr(b.left);
            String right = genExpr(b.right);
            String tmp   = newTemp();
            emit(tmp + " = " + left + " " + b.op + " " + right);
            return tmp;
        }
        throw new RuntimeException("Unknown expr node: " + node.getClass().getSimpleName());
    }

    // ─────────────────────────────────────────────
    // PHASE 5 — CODE OPTIMIZATION
    // ─────────────────────────────────────────────

    static boolean isNumeric(String s) {
        try { Double.parseDouble(s); return true; }
        catch (Exception e) { return false; }
    }

    static double numVal(String s) { return Double.parseDouble(s); }

    static String fmtNum(double v) {
        return v == (int) v ? String.valueOf((int) v) : String.valueOf(v);
    }

    // Pass 1: Constant Folding
    static List<String> constantFolding(List<String> instrs) {
        List<String> result = new ArrayList<>();
        Pattern p = Pattern.compile("^(\\w+)\\s*=\\s*([\\d.]+)\\s*([+\\-*/])\\s*([\\d.]+)$");
        for (String instr : instrs) {
            Matcher m = p.matcher(instr);
            if (m.matches()) {
                String dst = m.group(1);
                double a = numVal(m.group(2)), b = numVal(m.group(4));
                String op = m.group(3);
                double val;
                switch (op) {
                    case "+": val = a + b; break;
                    case "-": val = a - b; break;
                    case "*": val = a * b; break;
                    case "/":
                        if (b == 0) { result.add(instr); continue; }
                        val = a / b; break;
                    default: result.add(instr); continue;
                }
                result.add(dst + " = " + fmtNum(val));
            } else {
                result.add(instr);
            }
        }
        return result;
    }

    // Pass 2: Copy Propagation
    static List<String> copyPropagation(List<String> instrs) {
        // Count how many times each variable is assigned
        Map<String, Integer> assignCount = new LinkedHashMap<>();
        Pattern assignPat = Pattern.compile("^(\\w+)\\s*=");
        for (String instr : instrs) {
            Matcher m = assignPat.matcher(instr);
            if (m.find()) assignCount.merge(m.group(1), 1, Integer::sum);
        }

        Map<String, String> copies = new LinkedHashMap<>();
        List<String> result = new ArrayList<>();
        Pattern copyPat = Pattern.compile("^(\\w+)\\s*=\\s*([\\w.]+)$");

        for (String instr : instrs) {
            Matcher m = copyPat.matcher(instr);
            if (m.matches()) {
                String dst = m.group(1), src = m.group(2);
                src = copies.getOrDefault(src, src);
                if (assignCount.getOrDefault(dst, 0) == 1)
                    copies.put(dst, src);
                result.add(dst + " = " + src);
            } else {
                String newInstr = instr;
                for (Map.Entry<String, String> e : copies.entrySet())
                    newInstr = newInstr.replaceAll("\\b" + Pattern.quote(e.getKey()) + "\\b", e.getValue());
                result.add(newInstr);
            }
        }
        return result;
    }

    // Pass 3: Dead Temporary Elimination
    static List<String> deadTempElimination(List<String> instrs) {
        Pattern tempPat = Pattern.compile("\\bt\\d+\\b");
        Map<String, Integer> readCount = new LinkedHashMap<>();

        for (String instr : instrs) {
            Matcher mLhs = Pattern.compile("^(t\\d+)\\s*=").matcher(instr);
            int rhsStart = 0;
            if (mLhs.find()) rhsStart = mLhs.end();
            Matcher mTemps = tempPat.matcher(instr.substring(rhsStart));
            while (mTemps.find()) readCount.merge(mTemps.group(), 1, Integer::sum);
        }

        List<String> result = new ArrayList<>();
        for (String instr : instrs) {
            Matcher mLhs = Pattern.compile("^(t\\d+)\\s*=").matcher(instr);
            if (mLhs.find() && readCount.getOrDefault(mLhs.group(1), 0) == 0)
                continue; // dead temp — drop
            result.add(instr);
        }
        return result;
    }

    static List<String> optimize(List<String> instrs) {
        List<String> opt = constantFolding(instrs);
        opt = copyPropagation(opt);
        opt = deadTempElimination(opt);
        return opt;
    }

    // ─────────────────────────────────────────────
    // PHASE 6 — TARGET CODE GENERATION (Pseudo Assembly)
    // ─────────────────────────────────────────────
    static List<String> generateTarget(List<String> instrs) {
        List<String> asm = new ArrayList<>();
        Pattern binPat  = Pattern.compile("^(\\w+)\\s*=\\s*(\\S+)\\s*([+\\-*/]|<=|>=|==|!=|<|>)\\s*(\\S+)$");
        Pattern copyPat = Pattern.compile("^(\\w+)\\s*=\\s*(\\S+)$");
        Map<String,String> opToArith = new LinkedHashMap<>();
        opToArith.put("+","ADD"); opToArith.put("-","SUB"); opToArith.put("*","MUL"); opToArith.put("/","DIV");
        Map<String,String> opToCmp = new LinkedHashMap<>();
        opToCmp.put("<","CMP_LT"); opToCmp.put(">","CMP_GT"); opToCmp.put("==","CMP_EQ");
        opToCmp.put("!=","CMP_NEQ"); opToCmp.put("<=","CMP_LE"); opToCmp.put(">=","CMP_GE");

        for (String instr : instrs) {
            if (instr.startsWith("LABEL ")) { asm.add(instr); continue; }
            if (instr.startsWith("JMP "))   { asm.add(instr); continue; }
            if (instr.startsWith("JZ ")) {
                String[] p = instr.split(" ");
                asm.add("LOAD " + p[1]);
                asm.add("JZ " + p[2]);
                continue;
            }
            if (instr.startsWith("PRINT ")) {
                asm.add("LOAD " + instr.substring(6));
                asm.add("PRINT");
                continue;
            }
            Matcher m2 = binPat.matcher(instr);
            if (m2.matches()) {
                String dst = m2.group(1), a = m2.group(2), op = m2.group(3), b = m2.group(4);
                asm.add("LOAD " + a);
                if (opToArith.containsKey(op)) asm.add(opToArith.get(op) + " " + b);
                else asm.add(opToCmp.get(op) + " " + b);
                asm.add("STORE " + dst);
                continue;
            }
            Matcher m1 = copyPat.matcher(instr);
            if (m1.matches()) {
                asm.add("LOAD " + m1.group(2));
                asm.add("STORE " + m1.group(1));
                continue;
            }
            asm.add("; unhandled: " + instr);
        }
        return asm;
    }

    // ─────────────────────────────────────────────
    // PHASE 7 — EXECUTION ENGINE
    // ─────────────────────────────────────────────
    static Map<String, Double> memory = new LinkedHashMap<>();

    static double resolveVal(String s) {
        try { return Double.parseDouble(s); }
        catch (Exception e) {
            if (memory.containsKey(s)) return memory.get(s);
            throw new RuntimeException("Undefined variable at runtime: " + s);
        }
    }

    static double evalBinOp(double a, String op, double b) {
        switch (op) {
            case "+": return a + b;
            case "-": return a - b;
            case "*": return a * b;
            case "/":
                if (b == 0) throw new ArithmeticException("Runtime division by zero");
                return a / b;
            case "<":  return a < b  ? 1 : 0;
            case ">":  return a > b  ? 1 : 0;
            case "==": return a == b ? 1 : 0;
            case "!=": return a != b ? 1 : 0;
            case "<=": return a <= b ? 1 : 0;
            case ">=": return a >= b ? 1 : 0;
        }
        throw new RuntimeException("Unknown operator: " + op);
    }

    static String fmtVal(double v) {
        return v == (long) v ? String.valueOf((long) v) : String.valueOf(v);
    }

    static void execute(List<String> instrs) {
        // build label map
        Map<String, Integer> labelMap = new LinkedHashMap<>();
        for (int i = 0; i < instrs.size(); i++) {
            if (instrs.get(i).startsWith("LABEL "))
                labelMap.put(instrs.get(i).split(" ")[1], i);
        }

        Pattern binPat  = Pattern.compile("^(\\w+)\\s*=\\s*(\\S+)\\s*([+\\-*/]|<=|>=|==|!=|<|>)\\s*(\\S+)$");
        Pattern copyPat = Pattern.compile("^(\\w+)\\s*=\\s*(\\S+)$");

        int pc = 0, maxIter = 1_000_000, iter = 0;
        while (pc < instrs.size()) {
            if (iter++ > maxIter) throw new RuntimeException("Max iteration exceeded — possible infinite loop");
            String instr = instrs.get(pc);

            if (instr.startsWith("LABEL ")) { pc++; continue; }
            if (instr.startsWith("JMP "))   { pc = labelMap.get(instr.split(" ")[1]); continue; }
            if (instr.startsWith("JZ ")) {
                String[] p = instr.split(" ");
                pc = resolveVal(p[1]) == 0 ? labelMap.get(p[2]) : pc + 1;
                continue;
            }
            if (instr.startsWith("PRINT ")) {
                double v = resolveVal(instr.substring(6));
                System.out.println(fmtVal(v));
                pc++; continue;
            }

            Matcher m2 = binPat.matcher(instr);
            if (m2.matches()) {
                double a = resolveVal(m2.group(2)), b = resolveVal(m2.group(4));
                memory.put(m2.group(1), evalBinOp(a, m2.group(3), b));
                pc++; continue;
            }

            Matcher m1 = copyPat.matcher(instr);
            if (m1.matches()) {
                memory.put(m1.group(1), resolveVal(m1.group(2)));
                pc++; continue;
            }

            throw new RuntimeException("Cannot execute instruction: " + instr);
        }
    }

    // ─────────────────────────────────────────────
    // MAIN — Orchestrate all 7 phases
    // ─────────────────────────────────────────────
    public static void main(String[] args) {
        StringBuilder code = new StringBuilder();
        try {
            java.io.File file = new java.io.File("input.zen");
            if (file.exists()) {
                System.out.println("Reading from input.zen ...\n");
                Scanner sc = new Scanner(file);
                while (sc.hasNextLine()) code.append(sc.nextLine()).append("\n");
                sc.close();
            } else {
                System.out.println("Enter ZenLang program (blank line to finish):");
                Scanner sc = new Scanner(System.in);
                while (sc.hasNextLine()) {
                    String line = sc.nextLine();
                    if (line.isEmpty()) break;
                    code.append(line).append("\n");
                }
            }
        } catch (Exception e) {
            System.out.println("Error reading input: " + e.getMessage()); return;
        }

        String source = code.toString();
        if (source.trim().isEmpty()) { System.out.println("No input provided."); return; }

        // ══ Phase 1: Lexical Analysis ══════════════════════════
        List<Token> tokens = tokenize(source);
        printTokens(tokens);

        // ══ Phase 2: Syntax Analysis ═══════════════════════════
        System.out.println("\n--- AST ---");
        ProgramNode ast = parse(tokens);
        System.out.println(repr(ast, 0));

        // ══ Phase 3: Semantic Analysis ══════════════════════════
        System.out.println("\n--- SYMBOL TABLE ---");
        analyze(ast);
        semWarnings.forEach(System.out::println);
        semErrors.forEach(System.out::println);
        if (symbolTable.isEmpty()) System.out.println("(empty)");
        else symbolTable.forEach((k, v) -> System.out.println(k + " : " + v));

        if (semErrors.stream().anyMatch(e -> e.startsWith("Error"))) {
            System.out.println("\nCompilation aborted due to semantic errors.");
            return;
        }

        // ══ Phase 4: Three-Address Code ═════════════════════════
        System.out.println("\n--- THREE ADDRESS CODE ---");
        generateTAC(ast);
        tac.forEach(System.out::println);

        // ══ Phase 5: Optimization ════════════════════════════════
        System.out.println("\n--- OPTIMIZED CODE ---");
        List<String> optTac = optimize(new ArrayList<>(tac));
        optTac.forEach(System.out::println);

        // ══ Phase 6: Target Code Generation ═════════════════════
        System.out.println("\n--- TARGET CODE ---");
        List<String> asm = generateTarget(optTac);
        asm.forEach(System.out::println);

        // ══ Phase 7: Execution ═══════════════════════════════════
        System.out.println("\n--- PROGRAM OUTPUT ---");
        try {
            execute(optTac);
        } catch (Exception ex) {
            System.out.println("Runtime error: " + ex.getMessage());
        }

        System.out.println("\n--- FINAL MEMORY STATE ---");
        boolean hasUserVars = false;
        for (Map.Entry<String, Double> e : memory.entrySet()) {
            if (!e.getKey().matches("t\\d+")) {
                System.out.println(e.getKey() + " = " + fmtVal(e.getValue()));
                hasUserVars = true;
            }
        }
        if (!hasUserVars) System.out.println("(empty)");
    }
}