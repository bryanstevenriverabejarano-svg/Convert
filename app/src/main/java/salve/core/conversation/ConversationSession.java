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
    private long contextFloor;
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

    public synchronized void close() { closed = true; }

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
        addUser(content, true);
    }

    public synchronized void addUser(String content, boolean factual) {
        loadSaved();
        if (closed) return;
        if (factual) {
            if (location != null && location.isDeniedBy(content)) location = null;
            SessionLocation declared = SessionLocation.fromUser(content, clock.millis());
            if (declared != null) location = declared;
        }
        add(ChatMessage.Role.USER, content);
    }

    public synchronized void addAssistant(String content) {
        add(ChatMessage.Role.ASSISTANT, content);
    }

    private void add(ChatMessage.Role role, String content) {
        loadSaved();
        if (closed) return;
        append(role, content, Math.max(clock.millis(), contextFloor));
        if (persistence != null) persistence.save(new ArrayList<>(messages));
    }

    private void append(ChatMessage.Role role, String content, long timestamp) {
        if (content == null || content.trim().isEmpty()) return;
        if (content.length() > maxChars) {
            String marker = "\n[Contenido truncado por el límite de contexto]";
            content = content.substring(0, maxChars - marker.length()) + marker;
        }
        messages.addLast(new ChatMessage(role, content, timestamp));
        contentChars += content.length();
        while (messages.size() > maxMessages || contentChars > maxChars) {
            contentChars -= messages.removeFirst().getContent().length();
        }
    }

    public synchronized List<ChatMessage> snapshot() {
        loadSaved();
        List<ChatMessage> current = new ArrayList<>();
        for (ChatMessage m : messages) if (m.getTimestamp() >= contextFloor) current.add(m);
        return Collections.unmodifiableList(current);
    }

    public synchronized boolean hasPriorContext() {
        loadSaved();
        return !snapshot().isEmpty();
    }

    public synchronized String asPromptTranscript() {
        loadSaved();
        StringBuilder out = new StringBuilder();
        for (ChatMessage message : snapshot()) {
            out.append(message.getRole() == ChatMessage.Role.USER ? "USUARIO: " : "SALVE: ")
                    .append(message.getContent())
                    .append('\n');
        }
        return out.toString().trim();
    }

    /** Select a new working-context episode, without deleting the checkpoint or any long-term record.
     * The persisted story controller restores this boundary on every dispatch. */
    public synchronized void selectContext(long boundaryAt) {
        loadSaved();
        if (boundaryAt > contextFloor) {
            contextFloor = boundaryAt;
            location = null;
        }
    }

    /** New boundary must exclude even an old message sharing the same millisecond.
     * Return its exact value for persistence alongside the story controller. */
    public synchronized long beginContext(long now) {
        loadSaved();
        long latest = messages.isEmpty() ? 0 : messages.peekLast().getTimestamp();
        long next = Math.max(now, Math.max(contextFloor, latest) + 1);
        selectContext(next);
        return next;
    }

    /** Only current, explicitly declared location; survives transcript eviction but not clear/restart. */
    public synchronized String relevantLocationContext(String query) {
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
        messages.clear();
        contentChars = 0;
        location = null;
        if (persistence != null) persistence.save(new ArrayList<>(messages));
    }
}
