package com.example.datamodel.me;

import java.util.List;

/**
 * The authenticated caller: who they are, and every authority their roles grant.
 *
 * <p>This exists for the separate Vaadin console, which has no database of its own and so cannot
 * look a user up. The console logs in by presenting the submitted credentials here over HTTP Basic:
 * a 200 means they are valid, and the returned authorities are what it uses to decide which views
 * that user may open. Authorities already carry both forms — {@code product:write} and
 * {@code ROLE_ADMIN} — so a single list serves both permission checks and Vaadin's
 * {@code @RolesAllowed}.
 */
public record MeResponse(String username, List<String> authorities) {

}
