lexer grammar ElogLexer;

// Token names describe presentation. ElogEditor recognizes COMMENT_, STRING_,
// NUMBER_, KEYWORD_, PREDICATE_, OBJECT_, PACKAGE_, OP_, and BRACKET_ prefixes.
// Keep this grammar free of embedded Java actions and semantic predicates.

COMMENT_LINE : '//' ~[\r\n]* -> channel(HIDDEN);
COMMENT_BLOCK : '/*' .*? ('*/' | EOF) -> channel(HIDDEN);
COMMENT_INLINE : '\u0060' ~[\u0060\r\n]* '\u0060'? -> channel(HIDDEN);

// Incomplete literals remain a single colored token while the user types.
// Escape spellings are preserved; their meaning belongs to the interpreter.
STRING_DOUBLE : '"' ('\\' ~[\r\n] | ~["\\\r\n])* ('"' | '\\'?);
STRING_NAME : '\'' ('\\' ~[\r\n] | ~['\\\r\n])* ('\'' | '\\'?);

KEYWORD_DECL : '$' [\p{Lu}\p{Lt}] NAME_CONTINUE*;
KEYWORD_MODIFIER : '$' [\p{Ll}] NAME_CONTINUE*;
KEYWORD_OTHER : '$' [\p{L}_] NAME_CONTINUE*;

PREDICATE_NAME : '_'* [\p{Lu}\p{Lt}] NAME_CONTINUE*;
OBJECT_NAME : '_'* [\p{Ll}] NAME_CONTINUE*;
NAME_OTHER : '_'* [\p{L}] NAME_CONTINUE*;
PACKAGE_ROOT : '◆';

NUMBER_DECIMAL : [0-9]+ ('.' [0-9]+)?;

OP_BIDIRECTION : '<->';
OP_FOLLOWS : '->';
OP_ASSIGN : ':=';
OP_SAME : '≡';
OP_NOT : '¬';
OP_LE : '<=' | '≤';
OP_GE : '>=' | '≥';
OP_NE : '<>' | '!=' | '≠';
OP_LT : '<';
OP_GT : '>';
OP_EQUAL : '=';
OP_OR : '|';
OP_PLUS : '+';
OP_MINUS : '-';
OP_MULTIPLY : '*';
OP_VIEW : '/';
OP_QUERY : '?';
OP_ENVELOPE : '..';
OP_COLON : ':';

BRACKET_PAREN_OPEN : '(';
BRACKET_PAREN_CLOSE : ')';
BRACKET_SQUARE_OPEN : '[';
BRACKET_SQUARE_CLOSE : ']';
BRACKET_BRACE_OPEN : '{';
BRACKET_BRACE_CLOSE : '}';
BRACKET_MACRO_OPEN : '⟪';
BRACKET_MACRO_CLOSE : '⟫';
BRACKET_CUSTOM_OPEN : '«';
BRACKET_CUSTOM_CLOSE : '»';

PUNCT_COMMA : ',';
PUNCT_SEMICOLON : ';';
PUNCT_DOT : '.';

WHITESPACE : [\p{White_Space}\uFEFF]+ -> channel(HIDDEN);
ERROR_CHARACTER : .;

fragment NAME_CONTINUE : [\p{L}\p{M}\p{N}_];
