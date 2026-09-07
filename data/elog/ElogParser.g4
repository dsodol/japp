parser grammar ElogParser;

options { tokenVocab=ElogLexer; }

// Editor grammar for the current Omega notation. Operators are preserved in
// source order: their precedence and interpretation belong to normalization.
// An unfinished final sentence is accepted while editing.
document : contents EOF;
contents : (sentence PUNCT_SEMICOLON | PUNCT_SEMICOLON)* sentence?;
sentence : expression ((OP_FOLLOWS | OP_BIDIRECTION) expression)*;
expression : term ((PUNCT_COMMA | OP_OR) term)*;
term : element+;

element
    : name
    | keyword
    | literal
    | operator
    | PUNCT_DOT
    | parenthesized
    | orderedScope
    | unorderedScope
    | macroArguments
    | customScope
    ;

name : PREDICATE_NAME | OBJECT_NAME | NAME_OTHER | PACKAGE_ROOT;
keyword : KEYWORD_DECL | KEYWORD_MODIFIER | KEYWORD_OTHER;
literal : NUMBER_DECIMAL | STRING_DOUBLE | STRING_NAME;
operator
    : OP_ASSIGN | OP_SAME | OP_NOT | OP_LE | OP_GE | OP_NE
    | OP_LT | OP_GT | OP_EQUAL | OP_PLUS | OP_MINUS | OP_MULTIPLY
    | OP_VIEW | OP_QUERY | OP_ENVELOPE | OP_COLON
    ;

parenthesized : BRACKET_PAREN_OPEN contents BRACKET_PAREN_CLOSE;
orderedScope : BRACKET_SQUARE_OPEN contents BRACKET_SQUARE_CLOSE;
unorderedScope : BRACKET_BRACE_OPEN contents BRACKET_BRACE_CLOSE;
macroArguments : BRACKET_MACRO_OPEN contents BRACKET_MACRO_CLOSE;
customScope : BRACKET_CUSTOM_OPEN contents BRACKET_CUSTOM_CLOSE;
