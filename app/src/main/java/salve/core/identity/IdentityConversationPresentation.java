package salve.core.identity;

/** Conversational phrasing only. No access checks, identity writes, or authentication side effects. */
public final class IdentityConversationPresentation {
    private IdentityConversationPresentation() {}

    public static String presumedCreator(String firstName) {
        return "Creo que eres " + firstName + ", mi creador. Por ahora lo supongo por el teléfono. ¿Eres tú?";
    }

    public static String uncertainCreator(String firstName, boolean claimedCreator) {
        return claimedCreator
                ? "Me dices que eres " + firstName + ". Puedo llamarte así, aunque aún no sé con certeza quién escribe."
                : "Todavía no sé con certeza quién me habla. ¿Cómo te llamas?";
    }
}
