package dev.streamoverlay.command;

/**
 * A small unit of work that crosses from an HTTP or background thread into client ownership.
 *
 * <p>Commands are created after validation and carry only immutable data, so the only thing that
 * happens on the client thread is the mutation itself.
 */
@FunctionalInterface
public interface ClientCommand {
    void execute(ClientCommandContext context);
}
