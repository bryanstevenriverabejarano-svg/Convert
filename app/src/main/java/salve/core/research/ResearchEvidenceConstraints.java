package salve.core.research;

/** Controller-selected GBNF syntax. Content and relevance are independently checked in Java. */
public final class ResearchEvidenceConstraints {
    private ResearchEvidenceConstraints() {}
    public static String gbnf() {
        return "root ::= \"{\" ws \"\\\"relevant\\\"\" ws \":\" ws (positive | negative) ws \"}\" ws\n"
                + "positive ::= \"true\" ws \",\" ws \"\\\"ids\\\"\" ws \":\" ws \"[\" ws id (ws \",\" ws id)? (ws \",\" ws id)? ws \"]\"\n"
                + "negative ::= \"false\" ws \",\" ws \"\\\"ids\\\"\" ws \":\" ws \"[\" ws \"]\"\n"
                + "id ::= \"\\\"E\" ([1-9] | [1-3] [0-9] | \"4\" [0-8]) \"\\\"\"\n"
                + "ws ::= [ \\t\\n\\r]*\n";
    }
}
