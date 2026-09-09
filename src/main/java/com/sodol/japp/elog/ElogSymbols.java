package com.sodol.japp.elog;

import java.nio.file.Path;
import java.util.*;

/**
 * Source-level declarations and scopes for editor assistance. Uses the configured grammar's
 * tokens, preserves UTF-16 positions, and accepts incomplete sentences without executing Elog.
 */
public final class ElogSymbols {
    public record Token(String text, String kind, int start, int end) {
        boolean name() {
            return kind.startsWith("PREDICATE_") || kind.startsWith("OBJECT_")
                    || kind.equals("NAME_OTHER") || kind.equals("PACKAGE_ROOT") || text.equals("$root");
        }
    }

    public record PackageAt(int offset, String name) {}

    public static final class Scope {
        public final Scope parent;
        public final int start;
        public final int end;
        public final boolean ordered;
        public final boolean rule;
        public final List<PackageAt> packages = new ArrayList<>();
        public String receiver = "";
        public boolean simpleRule;
        public boolean transparent;
        public int arrow;

        Scope(Scope parent, int start, int end, boolean ordered, boolean rule) {
            this.parent = parent;
            this.start = start;
            this.end = end;
            this.ordered = ordered;
            this.rule = rule;
            packages.add(new PackageAt(start, parent == null ? "◆" : parent.packageAt(start)));
        }

        public boolean contains(int offset) { return offset >= start && offset <= end; }

        public boolean encloses(Scope other) {
            for (Scope next = other; next != null; next = next.parent) {
                if (next == this) return true;
            }
            return false;
        }

        public String packageAt(int offset) {
            String name = packages.getFirst().name();
            for (PackageAt item : packages) {
                if (item.offset() > offset) break;
                name = item.name();
            }
            return name;
        }
    }

    public static final class Symbol {
        public final Document document;
        public final Scope scope;
        public final String name;
        public final String kind;
        /** Empty for a lexical name, a source receiver/path for a member. */
        public final String owner;
        public final String qualified;
        public final int start;
        public final int end;
        public final boolean exported;
        public final List<String> types = new ArrayList<>();
        public final String signature;
        public final String documentation;

        Symbol(Document document, Scope scope, String name, String kind, String owner,
               String qualified, int start, int end, boolean exported, String signature) {
            this.document = document;
            this.scope = scope;
            this.name = name;
            this.kind = kind;
            this.owner = owner;
            this.qualified = qualified;
            this.start = start;
            this.end = end;
            this.exported = exported;
            this.signature = signature;
            this.documentation = document.documentationAt(start);
        }

        public String identity() { return document.path + ":" + start; }
        public int line() { return document.lineAt(start); }
        public boolean member() { return !owner.isEmpty(); }
    }

    public record Fact(Scope scope, int offset, String subject, String predicate) {}
    public record Relation(Scope scope, List<String> premises, String conclusion) {}
    private record Name(String text, int first, int last, int after) {}

    public static final class Document {
        public final Path path;
        public final String source;
        public final List<Token> tokens = new ArrayList<>();
        public final List<Scope> scopes = new ArrayList<>();
        public final List<Symbol> symbols = new ArrayList<>();
        public final List<Fact> facts = new ArrayList<>();
        public final List<Relation> relations = new ArrayList<>();
        private final List<ElogGrammar.Span> protectedSpans = new ArrayList<>();
        private final Map<Integer, Integer> pairs = new HashMap<>();
        private final Set<Integer> peerDeclarations = new HashSet<>();

        private Document(Path path, ElogGrammar.Analysis analysis) {
            this.path = path;
            this.source = analysis.source();
            for (ElogGrammar.Span span : analysis.tokens()) {
                if (span.name().startsWith("COMMENT_") || span.name().startsWith("STRING_")) {
                    protectedSpans.add(span);
                }
                if (span.name().startsWith("WHITESPACE") || span.name().startsWith("COMMENT_")) continue;
                tokens.add(new Token(source.substring(span.start(), span.end()), span.name(), span.start(), span.end()));
            }
            pairBrackets();
            Scope root = new Scope(null, 0, source.length(), false, false);
            scopes.add(root);
            parseBlock(root, 0, tokens.size());
            removePeerRedeclarations();
            collectRelations();
        }

        public Scope scopeAt(int offset) {
            Scope found = scopes.getFirst();
            for (Scope scope : scopes) {
                if (scope.contains(offset) && found.encloses(scope)) found = scope;
            }
            return found;
        }

        public boolean protectedAt(int offset) {
            for (ElogGrammar.Span span : protectedSpans) {
                if (offset >= span.start() && offset < span.end()) return true;
            }
            return false;
        }

        public int tokenAt(int offset) {
            for (int i = 0; i < tokens.size(); i++) {
                Token token = tokens.get(i);
                if (offset >= token.start() && offset < token.end()) return i;
            }
            return -1;
        }

        public int tokenBefore(int offset) {
            for (int i = tokens.size() - 1; i >= 0; i--) {
                if (tokens.get(i).end() <= offset) return i;
            }
            return -1;
        }

        public int lineAt(int offset) {
            int line = 1;
            for (int i = 0; i < Math.min(offset, source.length()); i++) if (source.charAt(i) == '\n') line++;
            return line;
        }

        /** Receiver immediately before a dot, including chained member/function access. */
        public String expressionEndingAt(int index) {
            if (index < 0 || index >= tokens.size()) return "";
            Token token = tokens.get(index);
            String tail;
            int before;
            if (token.name()) {
                tail = token.text();
                before = index - 1;
                if (before >= 0 && tokens.get(before).text().equals("◆")) {
                    tail = "◆" + tail;
                    before--;
                }
            } else if (token.text().equals(")") && pairs.containsKey(index)) {
                int opening = pairs.get(index);
                return expressionEndingAt(opening - 1) + "()";
            } else {
                return "";
            }
            if (before >= 0 && tokens.get(before).text().equals(".")) {
                String head = expressionEndingAt(before - 1);
                if (!head.isEmpty()) return head + "." + tail;
            }
            return tail;
        }

        private void pairBrackets() {
            Deque<Integer> stack = new ArrayDeque<>();
            for (int i = 0; i < tokens.size(); i++) {
                String text = tokens.get(i).text();
                int opening = "([{⟪«".indexOf(text);
                int closing = ")]}⟫»".indexOf(text);
                if (text.length() == 1 && opening >= 0) stack.push(i);
                else if (text.length() == 1 && closing >= 0 && !stack.isEmpty()) {
                    int left = stack.peek();
                    if ("([{⟪«".indexOf(tokens.get(left).text()) == closing) {
                        stack.pop();
                        pairs.put(left, i);
                        pairs.put(i, left);
                    }
                }
            }
            for (int left : stack) pairs.put(left, tokens.size());
        }

        private int next(int index, int limit) {
            int paired = pairs.getOrDefault(index, -1);
            return paired > index ? Math.min(paired + 1, limit) : index + 1;
        }

        private int top(int start, int end, String... values) {
            for (int i = start; i < end; i = next(i, end)) {
                for (String value : values) if (tokens.get(i).text().equals(value)) return i;
            }
            return -1;
        }

        private void parseBlock(Scope scope, int start, int end) {
            for (int from = start; from < end;) {
                int semicolon = top(from, end, ";");
                int to = semicolon < 0 ? end : semicolon;
                if (from < to) parseSentence(scope, from, to);
                from = to + 1;
            }
        }

        private void parseSentence(Scope scope, int start, int end) {
            String first = tokens.get(start).text();
            if (first.equals("$DefaultPackage")) {
                Name name = name(start + 1, end);
                if (name != null) scope.packages.add(new PackageAt(tokens.get(start).start(), qualify(name.text(), scope, tokens.get(start).start())));
                return;
            }
            if (first.equals("$peers")) {
                int before = symbols.size();
                parseItems(scope, start + 1, end, false);
                for (int i = before; i < symbols.size(); i++) peerDeclarations.add(symbols.get(i).start);
                return;
            }
            if (first.equals("$Predicate")) {
                for (int i = start + 1; i < end;) {
                    Name name = name(i, end);
                    if (name == null) break;
                    declare(scope, name, "predicate", false, start, end);
                    i = name.after();
                    if (i < end && tokens.get(i).text().equals(",")) i++;
                    else break;
                }
                return;
            }
            if (first.equals("$Function") || first.equals("$Macro")
                    || (first.equals("$function") && top(start + 1, end, "(") >= 0)) {
                parseCallable(scope, start, end, first.equals("$Macro") ? "macro" : "function");
                return;
            }
            if (first.equals("$Enaming") || first.equals("$OrderedEnaming")) {
                parseEnaming(scope, start, end);
                return;
            }
            int arrow = top(start, end, "->", "<->");
            if (arrow >= 0) {
                Scope rule = new Scope(scope, tokens.get(start).start(), endOffset(end), false, true);
                rule.arrow = tokens.get(arrow).start();
                scopes.add(rule);
                rule.simpleRule = parseItems(rule, start, arrow, true);
                List<Symbol> objects = new ArrayList<>();
                for (Symbol symbol : symbols) {
                    if (symbol.scope == rule && symbol.kind.equals("object")) objects.add(symbol);
                }
                if (objects.size() == 1) rule.receiver = objects.getFirst().name;
                parsePart(rule, arrow + 1, end);
                return;
            }
            parsePart(scope, start, end);
        }

        private void parsePart(Scope scope, int start, int end) {
            if (start >= end) return;
            int opening = start;
            if (tokens.get(opening).text().equals("..")) opening++;
            if (opening < end && Set.of("{", "[", "«").contains(tokens.get(opening).text())) {
                int close = pairs.getOrDefault(opening, end);
                if (close >= end - 1) {
                    Scope child = new Scope(scope, tokens.get(opening).end(), endOffset(Math.min(close, end)),
                            tokens.get(opening).text().equals("["), false);
                    child.receiver = scope.receiver;
                    child.transparent = opening > start;
                    scopes.add(child);
                    parseBlock(child, opening + 1, Math.min(close, end));
                    return;
                }
            }
            parseItems(scope, start, end, false);
        }

        /** True only for an antecedent made of declarations and positive unary descriptions. */
        private boolean parseItems(Scope scope, int start, int end, boolean antecedent) {
            boolean simple = true;
            for (int from = start; from < end;) {
                int comma = top(from, end, ",");
                int to = comma < 0 ? end : comma;
                simple &= parseItem(scope, from, to, antecedent);
                from = to + 1;
            }
            return simple;
        }

        private boolean parseItem(Scope scope, int start, int end, boolean local) {
            if (start >= end) return true;
            String first = tokens.get(start).text();
            if (Set.of("$object", "$predicate", "$function").contains(first)) {
                Name binding = name(start + 1, end);
                if (binding == null) return false;
                String kind = first.equals("$predicate") ? "predicate parameter"
                        : first.equals("$function") ? "function parameter" : "object";
                declare(scope, binding, kind, true, start, end);
                return true;
            }
            if (Set.of("$peers", "$local", "$field").contains(first)) {
                return parseItem(scope, start + 1, end, local || !first.equals("$peers"));
            }
            if (Set.of("$exists", "$onlyOne", "$oneOrMore", "$selectEachUnique", "$select").contains(first)) {
                parseItem(scope, start + 1, end, local);
                return false;
            }
            Name name = name(start, end);
            if (name != null) {
                int after = name.after();
                if (after == end || tokens.get(after).text().equals(":") || tokens.get(after).text().equals(":=")) {
                    Symbol symbol = declare(scope, name, initialUpper(name.text()) ? "predicate parameter" : "object",
                            local, start, end);
                    if (after < end && tokens.get(after).text().equals(":")) {
                        Name type = name(after + 1, end);
                        if (type != null) {
                            symbol.types.add(type.text());
                            facts.add(new Fact(scope, tokens.get(start).start(), name.text(), type.text()));
                        }
                    }
                    return after == end || tokens.get(after).text().equals(":");
                }
                int call = after;
                if (call < end && tokens.get(call).text().equals("⟪")) call = next(call, end);
                if (call < end && tokens.get(call).text().equals("(")) {
                    int close = pairs.getOrDefault(call, end);
                    Name subject = name(call + 1, Math.min(close, end));
                    if (subject != null && subject.after() == close && close == end - 1) {
                        facts.add(new Fact(scope, tokens.get(start).start(), subject.text(), name.text()));
                        return true;
                    }
                }
            }
            // A typed tribe, e.g. (x, y):Integer, declares each member.
            if (Set.of("(", "[").contains(first)) {
                int close = pairs.getOrDefault(start, end);
                if (close + 1 < end && tokens.get(close + 1).text().equals(":")) {
                    Name type = name(close + 2, end);
                    if (type != null) {
                        for (int i = start + 1; i < close; i++) {
                            Name member = name(i, close);
                            if (member == null) continue;
                            Symbol symbol = declare(scope, member, "object", local, start, end);
                            symbol.types.add(type.text());
                            facts.add(new Fact(scope, tokens.get(i).start(), member.text(), type.text()));
                            i = member.after();
                        }
                        return true;
                    }
                }
            }
            return false;
        }

        private void parseCallable(Scope scope, int start, int end, String kind) {
            Name name = name(start + 1, end);
            if (name == null) return;
            Symbol symbol = declare(scope, name, kind, false, start, end);
            Scope parameters = new Scope(scope, tokens.get(name.first()).start(), endOffset(end), false, false);
            scopes.add(parameters);
            int after = name.after();
            while (after < end && Set.of("⟪", "(", "[").contains(tokens.get(after).text())) {
                int close = pairs.getOrDefault(after, end);
                parseItems(parameters, after + 1, Math.min(close, end), true);
                after = Math.min(close + 1, end);
            }
            if (after < end && tokens.get(after).text().equals("/")) {
                Name base = name(after + 1, end);
                if (base != null) after = base.after();
            }
            if (after < end && tokens.get(after).text().equals(":")) {
                Name type = name(after + 1, end);
                if (type != null) symbol.types.add(type.text());
                else parsePart(parameters, after + 1, end);
            }
            int arrow = top(after, end, "->");
            if (arrow >= 0) parseItems(parameters, arrow + 1, end, false);
        }

        private void parseEnaming(Scope scope, int start, int end) {
            Name name = name(start + 1, end);
            if (name == null) return;
            Symbol base = declare(scope, name, "predicate", false, start, end);
            int equal = top(name.after(), end, "=");
            if (equal < 0) return;
            for (int i = equal + 1; i < end; i++) {
                Name member = name(i, end);
                if (member == null) continue;
                Token last = tokens.get(member.last());
                String memberName = last.text();
                String qualified = member.text().startsWith("◆") ? member.text() : base.qualified + "." + memberName;
                String owner = qualified.substring(0, qualified.lastIndexOf('.'));
                symbols.add(new Symbol(this, scope, memberName, "predicate", owner, qualified,
                        last.start(), last.end(), base.exported, snippet(start, end)));
                i = member.after() - 1;
            }
        }

        private Symbol declare(Scope scope, Name path, String kind, boolean local, int start, int end) {
            Token last = tokens.get(path.last());
            int dot = path.text().lastIndexOf('.');
            String owner = dot >= 0 ? path.text().substring(0, dot) : "";
            if (owner.isEmpty() && !local && scope.parent != null) owner = receiver(scope);
            String qualified;
            if (owner.isEmpty()) qualified = qualify(path.text(), scope, last.start());
            else if (staticPath(owner)) qualified = qualify(owner + "." + last.text(), scope, last.start());
            else {
                List<String> descriptions = directTypes(scope, owner, last.start());
                qualified = descriptions.isEmpty() ? owner + "." + last.text()
                        : qualify(descriptions.getFirst(), scope, last.start()) + "." + last.text();
            }
            boolean exported = lexicalScope(scope).parent == null && !kind.equals("object") && !kind.equals("predicate parameter")
                    && (owner.isEmpty() || staticPath(owner));
            for (Symbol previous : symbols) {
                if (previous.scope == scope && previous.start == last.start()) return previous;
            }
            Symbol symbol = new Symbol(this, scope, last.text(), kind, owner, qualified,
                    last.start(), last.end(), exported, snippet(start, end));
            symbols.add(symbol);
            return symbol;
        }

        public List<String> directTypes(Scope scope, String subject, int offset) {
            LinkedHashSet<String> found = new LinkedHashSet<>();
            for (Scope level = lexicalScope(scope); level != null; level = lexicalScope(level.parent)) {
                for (Fact fact : facts) {
                    if (lexicalScope(fact.scope()) == level && fact.subject().equals(subject)
                            && (!level.ordered || fact.offset() <= offset)) found.add(fact.predicate());
                }
                boolean declared = false;
                for (Symbol symbol : symbols) {
                    if (lexicalScope(symbol.scope) == level && symbol.name.equals(subject)
                            && (!level.ordered || symbol.start <= offset)) {
                        found.addAll(symbol.types);
                        declared = true;
                    }
                }
                if (declared) break;
            }
            return List.copyOf(found);
        }

        private void removePeerRedeclarations() {
            List<Symbol> repeated = new ArrayList<>();
            for (Symbol peer : symbols) {
                if (!peerDeclarations.contains(peer.start)) continue;
                for (Symbol declaration : symbols) {
                    if (!peerDeclarations.contains(declaration.start) && declaration.name.equals(peer.name)
                            && lexicalScope(declaration.scope) == lexicalScope(peer.scope)) {
                        repeated.add(peer);
                        break;
                    }
                }
            }
            symbols.removeAll(repeated);
        }

        private void collectRelations() {
            for (Scope rule : scopes) {
                if (!rule.rule || !rule.simpleRule || rule.receiver.isEmpty()) continue;
                List<String> premises = new ArrayList<>();
                for (Fact fact : facts) {
                    if (fact.scope() == rule && fact.offset() < rule.arrow && fact.subject().equals(rule.receiver)) {
                        premises.add(fact.predicate());
                    }
                }
                if (premises.isEmpty()) continue;
                for (Fact fact : facts) {
                    boolean body = fact.scope() == rule && fact.offset() > rule.arrow
                            || fact.scope().parent == rule && !fact.scope().rule && !fact.scope().transparent;
                    if (body && fact.subject().equals(rule.receiver)) {
                        relations.add(new Relation(rule, List.copyOf(premises), fact.predicate()));
                    }
                }
            }
        }

        private static String receiver(Scope scope) {
            for (Scope current = scope; current != null; current = current.parent) {
                if (!current.receiver.isEmpty()) return current.receiver;
            }
            return "";
        }

        private Name name(int start, int end) {
            if (start >= end || !tokens.get(start).name()) return null;
            StringBuilder text = new StringBuilder(tokens.get(start).text());
            int last = start;
            int after = start + 1;
            while (after < end) {
                if (tokens.get(last).text().equals("◆") && tokens.get(after).name()
                        && tokens.get(last).end() == tokens.get(after).start()) {
                    text.append(tokens.get(after).text());
                    last = after++;
                } else if (tokens.get(after).text().equals(".") && after + 1 < end && tokens.get(after + 1).name()) {
                    text.append('.').append(tokens.get(after + 1).text());
                    last = after + 1;
                    after += 2;
                } else break;
            }
            return new Name(text.toString(), start, last, after);
        }

        private int endOffset(int end) {
            return end < tokens.size() ? tokens.get(end).start() : source.length();
        }

        private String snippet(int start, int end) {
            String text = source.substring(tokens.get(start).start(), endOffset(end)).strip();
            return text.length() > 300 ? text.substring(0, 300) + "…" : text;
        }

        private String documentationAt(int offset) {
            int line = source.lastIndexOf('\n', Math.max(0, offset - 1));
            if (line < 0) return "";
            int end = line;
            int start = line;
            while (start > 0) {
                int previous = source.lastIndexOf('\n', start - 1) + 1;
                String text = source.substring(previous, start).strip();
                if (!text.startsWith("//")) break;
                start = Math.max(0, previous - 1);
            }
            if (start == end) return "";
            String comment = source.substring(start, end).strip();
            return comment.length() > 1000 ? comment.substring(0, 1000) : comment;
        }
    }

    public static Document analyze(Path path, ElogGrammar.Analysis analysis) {
        return new Document(path, analysis);
    }

    public static String qualify(String path, Scope scope, int offset) {
        if (path.startsWith("◆") || path.startsWith("$root")) return path;
        return scope.packageAt(offset) + "." + path;
    }

    public static Scope lexicalScope(Scope scope) {
        while (scope != null && scope.transparent) scope = scope.parent;
        return scope;
    }

    public static boolean initialUpper(String name) {
        int offset = 0;
        while (offset < name.length() && name.charAt(offset) == '_') offset++;
        return offset < name.length() && (Character.isUpperCase(name.codePointAt(offset))
                || Character.isTitleCase(name.codePointAt(offset)));
    }

    public static boolean staticPath(String path) {
        return path.startsWith("◆") || initialUpper(path);
    }

    private ElogSymbols() {}
}
