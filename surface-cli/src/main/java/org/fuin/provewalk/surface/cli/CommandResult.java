package org.fuin.provewalk.surface.cli;

/**
 * What a command answered.
 *
 * @param command The command.
 * @param exitCode Its exit code.
 * @param out Standard output.
 * @param err Standard error.
 */
public record CommandResult(Command command, int exitCode, String out, String err) {

    /** Returns this result if the command succeeded. */
    public CommandResult orThrow() throws CommandFailedException {
        if (exitCode != 0) {
            throw new CommandFailedException("\"" + command + "\" ended with exit code " + exitCode, out, err);
        }
        return this;
    }
}
