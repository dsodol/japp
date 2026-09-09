package com.sodol.japp.elog;

import java.nio.file.Path;
import java.util.*;

import static com.sodol.japp.elog.ElogSymbols.*;

/** Read-only assistance queries over a consistent collection of source documents. */
public final class ElogAssistance {
    public record Location(Path file, int start, int end, String source, int line, String label) {}
    public record Item(String label, String insertText, String detail, Location location) {}
    public record Result(String kind, int from, int to, List<Item> items, String message) {}
    private record Query(String receiver, String name, int from, int to, int offset) {}

    private static final List<String> KEYWORDS = List.of("$Predicate", "$Function", "$Macro", "$Enaming",
            "$OrderedEnaming", "$DefaultPackage", "$object", "$predicate", "$function", "$field",
            "$local", "$peers", "$exists", "$onlyOne", "$oneOrMore", "$select", "$selectEachUnique",
            "$default", "$not", "$root");
    private final List<Document> documents;
    private volatile boolean cancelled;

    public ElogAssistance(List<Document> documents) { this.documents = List.copyOf(documents); }

    public void cancel() { cancelled = true; }

    public Result query(Document document, String kind, int offset) {
        if (cancelled) return new Result(kind, offset, offset, List.of(), "");
        offset = Math.max(0, Math.min(offset, document.source.length()));
        boolean completion = kind.equals("complete");
        Query query = queryAt(document, offset, completion);
        if (document.protectedAt(completion ? Math.max(0, offset - 1) : offset)) {
            return new Result(kind, offset, offset, List.of(), "");
        }
        if (completion) return complete(document, query);
        List<Symbol> targets = resolve(document, query, 0);
        if (kind.equals("usages")) return usages(document, query, targets);
        List<Item> items = new ArrayList<>();
        for (Symbol symbol : targets) items.add(item(symbol));
        return new Result(kind, query.from(), query.to(), List.copyOf(items),
                items.isEmpty() ? "No declaration found in this scope." : "");
    }

    private Query queryAt(Document document, int offset, boolean completion) {
        int index = document.tokenAt(offset);
        if (completion || index < 0 || !document.tokens.get(index).name()
                && !document.tokens.get(index).kind().startsWith("KEYWORD_")) {
            int left = document.tokenAt(Math.max(0, offset - 1));
            if (left >= 0 && document.tokens.get(left).end() >= offset) index = left;
        }
        if (index >= 0) {
            Token token = document.tokens.get(index);
            if (token.name() || token.kind().startsWith("KEYWORD_") || token.text().equals("$")) {
                int end = completion ? Math.max(token.start(), Math.min(offset, token.end())) : token.end();
                String word = document.source.substring(token.start(), end);
                String receiver = index > 0 && document.tokens.get(index - 1).text().equals(".")
                        ? document.expressionEndingAt(index - 2) : "";
                return new Query(receiver, word, token.start(), token.end(), offset);
            }
        }
        int previous = document.tokenBefore(offset);
        String receiver = previous >= 0 && document.tokens.get(previous).text().equals(".")
                ? document.expressionEndingAt(previous - 1) : "";
        return new Query(receiver, "", offset, offset, offset);
    }

    private Result complete(Document document, Query query) {
        List<Item> items = new ArrayList<>();
        List<Symbol> available = query.receiver().isEmpty()
                ? visible(document, document.scopeAt(query.offset()), query.offset())
                : members(document, document.scopeAt(query.offset()), query.receiver(), query.offset(), 0);
        Set<String> seen = new HashSet<>();
        for (Symbol symbol : available) {
            if (!prefix(symbol.name, query.name()) || !seen.add(symbol.identity())) continue;
            items.add(item(symbol));
        }
        if (query.receiver().isEmpty() && (query.name().isEmpty() || query.name().startsWith("$"))) {
            for (String keyword : KEYWORDS) {
                if (prefix(keyword, query.name())) items.add(new Item(keyword, keyword, "Elog keyword", null));
            }
        }
        String packagePrefix = query.receiver().isEmpty() ? document.scopeAt(query.offset()).packageAt(query.offset()) + "."
                : staticPath(query.receiver()) ? qualify(query.receiver(), document.scopeAt(query.offset()), query.offset()) + "." : "";
        if (!packagePrefix.isEmpty()) {
            Set<String> packages = new TreeSet<>();
            for (Document source : documents) {
                for (Symbol symbol : source.symbols) {
                    if (!symbol.exported || !symbol.qualified.startsWith(packagePrefix)) continue;
                    String tail = symbol.qualified.substring(packagePrefix.length());
                    int dot = tail.indexOf('.');
                    if (dot > 0) packages.add(tail.substring(0, dot));
                }
            }
            for (String name : packages) {
                if (prefix(name, query.name())) items.add(new Item(name, name, "Package " + packagePrefix + name, null));
            }
        }
        items.sort(Comparator.comparing(Item::insertText, String.CASE_INSENSITIVE_ORDER).thenComparing(Item::detail));
        String message = items.size() > 100 ? "Showing the first 100 matches; type more to narrow the list." : "";
        if (items.size() > 100) items = new ArrayList<>(items.subList(0, 100));
        return new Result("complete", query.from(), query.to(), List.copyOf(items),
                items.isEmpty() ? "No completion matches." : message);
    }

    private static boolean prefix(String name, String prefix) {
        return name.regionMatches(true, 0, prefix, 0, prefix.length());
    }

    private List<Symbol> resolve(Document document, Query query, int depth) {
        if (cancelled || query.name().isEmpty() || depth > 10) return List.of();
        for (Symbol symbol : document.symbols) {
            if (symbol.start == query.from() && symbol.end == query.to()) return List.of(symbol);
        }
        List<Symbol> available = query.receiver().isEmpty()
                ? visible(document, document.scopeAt(query.offset()), query.offset())
                : members(document, document.scopeAt(query.offset()), query.receiver(), query.offset(), depth + 1);
        List<Symbol> matches = new ArrayList<>();
        for (Symbol symbol : available) if (symbol.name.equals(query.name())) matches.add(symbol);
        return matches;
    }

    private List<Symbol> visible(Document document, Scope scope, int offset) {
        List<Symbol> found = new ArrayList<>();
        Set<String> hidden = new HashSet<>();
        for (Scope level = lexicalScope(scope); level != null; level = lexicalScope(level.parent)) {
            Set<String> names = new HashSet<>();
            for (Symbol symbol : document.symbols) {
                if (lexicalScope(symbol.scope) != level || symbol.exported || hidden.contains(symbol.name)) continue;
                if (level.ordered && symbol.start > offset) continue;
                if (symbol.member() && staticPath(symbol.owner)
                        && !symbol.owner.equals(level.packageAt(offset))) continue;
                found.add(symbol);
                names.add(symbol.name);
            }
            hidden.addAll(names);
        }
        String currentPackage = scope.packageAt(offset);
        while (!currentPackage.isEmpty()) {
            Set<String> names = new HashSet<>();
            for (Document source : documents) {
                for (Symbol symbol : source.symbols) {
                    if (!symbol.exported || hidden.contains(symbol.name)
                            || !symbol.qualified.equals(currentPackage + "." + symbol.name)) continue;
                    found.add(symbol);
                    names.add(symbol.name);
                }
            }
            hidden.addAll(names);
            int dot = currentPackage.lastIndexOf('.');
            currentPackage = dot < 0 ? "" : currentPackage.substring(0, dot);
        }
        return found;
    }

    private List<Symbol> members(Document document, Scope scope, String receiver, int offset, int depth) {
        if (cancelled || depth > 10) return List.of();
        String qualified = staticPath(receiver) ? qualify(receiver, scope, offset) : "";
        Set<String> receiverTypes = types(document, scope, receiver, offset, depth + 1);
        List<Symbol> found = new ArrayList<>();
        for (Document source : documents) {
            for (Symbol symbol : source.symbols) {
                if (!qualified.isEmpty() && symbol.exported
                        && symbol.qualified.equals(qualified + "." + symbol.name)) {
                    found.add(symbol);
                    continue;
                }
                if (!symbol.member()) continue;
                boolean match;
                if (staticPath(symbol.owner)) {
                    match = symbol.qualified.equals(qualified + "." + symbol.name) && !qualified.isEmpty();
                    if (!match) {
                        String ownerName = qualify(symbol.owner, symbol.scope, symbol.start);
                        match = receiverTypes.contains(ownerName);
                    }
                } else {
                    List<String> owners = source.directTypes(symbol.scope, symbol.owner, symbol.start);
                    Set<String> required = new LinkedHashSet<>();
                    for (String owner : owners) required.addAll(typePaths(source, symbol.scope, owner, symbol.start, depth + 1));
                    match = !required.isEmpty() && receiverTypes.containsAll(required);
                    if (!match && source == document && receiver.equals(symbol.owner)) {
                        Symbol atUse = local(document, scope, receiver, offset);
                        Symbol atDeclaration = local(source, symbol.scope, symbol.owner, symbol.start);
                        match = atUse != null && atUse == atDeclaration;
                    }
                }
                if (match) found.add(symbol);
            }
        }
        return found;
    }

    private Symbol local(Document document, Scope scope, String name, int offset) {
        for (Scope level = lexicalScope(scope); level != null; level = lexicalScope(level.parent)) {
            for (Symbol symbol : document.symbols) {
                if (lexicalScope(symbol.scope) == level && symbol.name.equals(name)
                        && (!level.ordered || symbol.start <= offset)) return symbol;
            }
        }
        return null;
    }

    private Set<String> typePaths(Document document, Scope scope, String type, int offset, int depth) {
        if (cancelled || depth > 10) return Set.of();
        Symbol binding = local(document, scope, type, offset);
        if (binding != null && binding.kind.equals("predicate parameter")) {
            return Set.of(binding.identity() + "#" + type);
        }
        int dot = type.lastIndexOf('.');
        if (dot > 0 && !staticPath(type)) {
            Set<String> result = new LinkedHashSet<>();
            for (String owner : types(document, scope, type.substring(0, dot), offset, depth + 1)) {
                result.add(owner + type.substring(dot));
            }
            return result;
        }
        return Set.of(qualify(type, scope, offset));
    }

    private Set<String> types(Document document, Scope scope, String expression, int offset, int depth) {
        if (cancelled || depth > 10 || expression.isEmpty()) return Set.of();
        Set<String> found = new LinkedHashSet<>();
        boolean call = expression.endsWith("()");
        String path = call ? expression.substring(0, expression.length() - 2) : expression;
        int dot = path.lastIndexOf('.');
        List<Symbol> resolved;
        if (dot > 0 && !path.startsWith("◆")) {
            resolved = new ArrayList<>();
            for (Symbol member : members(document, scope, path.substring(0, dot), offset, depth + 1)) {
                if (member.name.equals(path.substring(dot + 1))) resolved.add(member);
            }
        } else {
            resolved = new ArrayList<>();
            for (Symbol symbol : visible(document, scope, offset)) {
                if (symbol.name.equals(path) || symbol.qualified.equals(path)) resolved.add(symbol);
            }
            for (String type : document.directTypes(scope, path, offset)) {
                found.addAll(typePaths(document, scope, type, offset, depth + 1));
            }
        }
        for (Symbol symbol : resolved) {
            if (symbol.kind.equals("predicate") && !call) found.add(symbol.qualified);
            for (String type : symbol.types) {
                found.addAll(typePaths(symbol.document, symbol.scope, type, symbol.start, depth + 1));
            }
            for (String type : symbol.document.directTypes(symbol.scope, symbol.name, symbol.start)) {
                found.addAll(typePaths(symbol.document, symbol.scope, type, symbol.start, depth + 1));
            }
        }
        // Only explicit, positive, unary rule relationships participate in this closure.
        boolean changed;
        int rounds = 0;
        do {
            changed = false;
            for (Document source : documents) {
                for (Relation relation : source.relations) {
                    boolean applies = true;
                    for (String premise : relation.premises()) {
                        if (!staticPath(premise) || !found.contains(qualify(premise, relation.scope(), relation.scope().start))) {
                            applies = false;
                            break;
                        }
                    }
                    if (applies && staticPath(relation.conclusion())) {
                        changed |= found.add(qualify(relation.conclusion(), relation.scope(), relation.scope().start));
                    }
                }
            }
        } while (changed && ++rounds < 100);
        return found;
    }

    private Result usages(Document current, Query query, List<Symbol> targets) {
        Set<String> identities = new HashSet<>();
        for (Symbol symbol : targets) identities.add(symbol.identity());
        if (identities.isEmpty()) return new Result("usages", query.from(), query.to(), List.of(), "No declaration found in this scope.");
        List<Item> result = new ArrayList<>();
        for (Document document : documents) {
            for (Token token : document.tokens) {
                if (cancelled) return new Result("usages", query.from(), query.to(), List.of(), "");
                if (!token.name()) continue;
                boolean declaration = false;
                for (Symbol symbol : document.symbols) if (symbol.start == token.start()) { declaration = true; break; }
                if (declaration) continue;
                Query occurrence = queryAt(document, token.start(), false);
                for (Symbol symbol : resolve(document, occurrence, 0)) {
                    if (!identities.contains(symbol.identity())) continue;
                    int line = document.lineAt(token.start());
                    Location location = new Location(document.path, token.start(), token.end(), document.source, line, token.text());
                    String origin = (document.path == null ? "Unsaved document" : document.path.toString()) + ":" + line;
                    result.add(new Item(origin, "", lineText(document, token.start()), location));
                    break;
                }
                if (result.size() >= 500) {
                    return new Result("usages", query.from(), query.to(), List.copyOf(result), "Showing the first 500 references.");
                }
            }
        }
        return new Result("usages", query.from(), query.to(), List.copyOf(result),
                result.isEmpty() ? "No references found." : result.size() + " references");
    }

    private static String lineText(Document document, int offset) {
        int start = document.source.lastIndexOf('\n', Math.max(0, offset - 1)) + 1;
        int end = document.source.indexOf('\n', offset);
        return document.source.substring(start, end < 0 ? document.source.length() : end).strip();
    }

    private static Item item(Symbol symbol) {
        String file = symbol.document.path == null ? "Unsaved document" : symbol.document.path.toString();
        String detail = symbol.kind + " · " + symbol.qualified + "\n" + symbol.signature
                + (symbol.documentation.isEmpty() ? "" : "\n" + symbol.documentation) + "\n" + file + ":" + symbol.line();
        Location location = new Location(symbol.document.path, symbol.start, symbol.end,
                symbol.document.source, symbol.line(), symbol.name);
        return new Item(symbol.name + " — " + symbol.kind + " ("
                + (symbol.document.path == null ? "unsaved" : symbol.document.path.getFileName()) + ":" + symbol.line() + ")",
                symbol.name, detail, location);
    }
}
