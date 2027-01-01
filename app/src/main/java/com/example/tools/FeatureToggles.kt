package com.example.tools

/**
 * Internal feature switches. Kept in one place so a module can be silenced
 * without deleting its code (useful when an external dependency is not usable
 * with the available/free credentials).
 */
object FeatureToggles {
    /**
     * Shodan exposure module. Disabled because the free Shodan API tier cannot run
     * filtered searches (public cameras / `has_screenshot:true`); only the paid
     * membership allows them. With the module off, its tools are never advertised to
     * the model and the God's Eye exposure layer stays empty, so the agent stops
     * promising functionality it cannot deliver. Flip to true to re-enable.
     */
    const val SHODAN_MODULE_ENABLED = false
}
