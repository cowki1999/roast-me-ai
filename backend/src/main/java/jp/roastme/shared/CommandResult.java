package jp.roastme.shared;

import java.util.Map;

/** HTTP status and body of a state-changing command. */
public record CommandResult(int status, Map<String, Object> body) {}
