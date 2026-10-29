package org.hopeturtles.wrangler.shore

/**
 * Where shore data comes from (app plan Phase 8; API spec in
 * `../turtleOS/docs/wrangler/03_v2_plan.md`, Phase D). None of these are
 * secrets: Wrangler is a public Buwana client (PKCE, no client secret).
 */
object Server {
    const val API_BASE = "https://hopeturtles.org/api/app/v2"

    const val BUWANA_AUTHORIZE = "https://buwana.ecobricks.org/authorize.php"
    const val BUWANA_TOKEN = "https://buwana.ecobricks.org/token.php"

    /**
     * Wrangler's own client in the Buwana App Manager. Empty until it's
     * registered there (redirect [REDIRECT_URI], scopes [SCOPES]); the
     * server needs the same value in `BUWANA_WRANGLER_CLIENT_ID`.
     */
    const val BUWANA_CLIENT_ID = "wran_cf5edf033a3c"

    /** Host form, not `:/`: Buwana's redirect normaliser rewrites `scheme:/x` to `scheme:///x`. */
    const val REDIRECT_URI = "org.hopeturtles.wrangler://oauth2redirect"

    /**
     * `buwana:basic` is "always granted" in the App Manager, but
     * `authorize.php` answers `invalid_scope` when it's asked for by name
     * (checked 2026-10-16). Ask for the OIDC standard ones instead; the
     * basic claims (buwana_id, email, given_name, earthling emoji) come
     * with the login regardless.
     */
    val SCOPES = listOf("openid", "email", "profile")

    val configured: Boolean get() = BUWANA_CLIENT_ID.isNotEmpty()
}
