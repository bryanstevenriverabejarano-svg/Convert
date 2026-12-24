package salve.core.conversation;

import java.time.Clock;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Objects;

/**
 * Memoria de corto plazo de una conversación.
 *
 * El checkpoint opcional conserva el hilo, separado de hechos de perfil y recuerdos.
 * Restaurar mensajes nunca ejecuta órdenes ni reactiva ubicación o autorizaciones.
 */
public final class ConversationSession {
    private static final int DEFAULT_MAX_MESSAGES = 16;
    private static final int DEFAULT_MAX_CHARS = 8000;

    private final int maxMessages;
    private final int maxChars;
    private final Clock clock;
    private int contentChars;
    private final Deque<ChatMessage> messages = new ArrayDeque<>();
    private SessionLocation location;
    private FileConversationStore persistence;
    private boolean loaded;
    private boolean closed;

    public ConversationSession() {
        this(DEFAULT_MAX_MESSAGES);
    }

    public ConversationSession(FileConversationStore persistence) {
        this();
        this.persistence = Objects.requireNonNull(persistence, "persistence");
    }

    /** Invoke on the conversation executor before accepting turns. */
    public synchronized void loadSaved() {
        if (persistence != null && !persistence.isCurrent()) {
            // A different activity/session explicitly reset this checkpoint.
            // Never serve or persist an older in-memory transcript afterwards.
            eraseMemory();
            closed = true;
        }
        if (loaded || closed) return;
        loaded = true;
        if (persistence != null) {
            for (ChatMessage message : persistence.load()) {
                append(message.getRole(), message.getContent(), message.getTimestamp());
            }
        }
    }

    public synchronized String persistenceWarning() {
        return persistence == null ? "" : persistence.warning();
    }

    public synchronized void close() { eraseMemory(); closed = true; }

    public synchronized boolean isClosed() { loadSaved(); return closed; }

    public ConversationSession(int maxMessages) {
        this(maxMessages, DEFAULT_MAX_CHARS);
    }

    public ConversationSession(int maxMessages, int maxChars) {
        this(maxMessages, maxChars, Clock.systemUTC());
    }

    public ConversationSession(int maxMessages, int maxChars, Clock clock) {
        if (maxMessages < 2) {
            throw new IllegalArgumentException("maxMessages debe ser al menos 2");
        }
        if (maxChars < 256) throw new IllegalArgumentException("maxChars debe ser al menos 256");
        this.maxMessages = maxMessages;
        this.maxChars = maxChars;
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    public synchronized void addUser(String content) {
        loadSaved();
        if (closed) return;
        if (location != null && location.isDeniedBy(content)) location = null;
        SessionLocation declared = SessionLocation.fromUser(content, clock.millis());
        if (declared != null) location = declared;
        add(ChatMessage.Role.USER, content);
    }

    public synchronized void addAssistant(String content) {
        add(ChatMessage.Role.ASSISTANT, content);
    }

    private void add(ChatMessage.Role role, String content) {
        loadSaved();
        if (closed || content == null || content.trim().isEmpty()) return;
        append(role, content, clock.millis());
        if (persistence != null) persistence.save(snapshot());
    }

    private void append(ChatMessage.Role role, String content, long timestamp) {
        if (content == null) return;
        content = content.trim();
        if (content.isEmpty()) return;
        if (content.length() > maxChars) {
            String marker = "\n[Contenido truncado por el límite de contexto]";
            int end = maxChars - marker.length();
            if (end > 0 && Character.isHighSurrogate(content.charAt(end - 1))
                    && Character.isLowSurrogate(content.charAt(end))) end--;
            content = content.substring(0, end) + marker;
        }
        ChatMessage message = new ChatMessage(role, content, timestamp);
        messages.addLast(message);
        contentChars += message.getContent().length();
        while (!messages.isEmpty() && (messages.size() > maxMessages || contentChars > maxChars)) {
            contentChars -= messages.removeFirst().getContent().length();
        }
    }

    public synchronized List<ChatMessage> snapshot() {
        loadSaved();
        return Collections.unmodifiableList(new ArrayList<>(messages));
    }

    public synchronized boolean hasPriorContext() {
        loadSaved();
        return !messages.isEmpty();
    }

    public synchronized String asPromptTranscript() {
        loadSaved();
        StringBuilder out = new StringBuilder();
        for (ChatMessage message : messages) {
            out.append(message.getRole() == ChatMessage.Role.USER ? "USUARIO: " : "SALVE: ")
                    .append(message.getContent())
                    .append('\n');
        }
        return out.toString().trim();
    }

    /** Only current, explicitly declared location; survives transcript eviction but not clear/restart. */
    public synchronized String relevantLocationContext(String query) {
        loadSaved();
        if (location != null && !location.isCurrent(clock.millis())) location = null;
        if (!SessionLocation.relevantTo(query)) return "";
        return location == null
                ? "UBICACIÓN TEMPORAL: no hay una ubicación actual declarada y vigente en esta sesión. "
                    + "Una residencia guardada o una declaración antigua no confirma dónde está el usuario ahora. "
                    + "No presentes ubicaciones del historial como actuales sin una nueva confirmación del usuario."
                : location.promptContext();
    }

    public synchronized void clear() {
        loadSaved();
        if (closed) return;
        eraseMemory();
        if (persistence != null) persistence.clear();
    }

    private void eraseMemory() {
        messages.clear();
        contentChars = 0;
        location = null;
    }
}
