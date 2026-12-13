package io.github.luoyunze.labmeasurement.domain

import kotlinx.serialization.json.Json

/**
 * The one JSON configuration both halves use.
 *
 * The client serializes requests with it, the service parses requests and writes responses with it. A single
 * instance is what stops the two sides from disagreeing about a detail that never appears in the contract:
 *
 * - `ignoreUnknownKeys` — §1 says an unknown field in a request body is ignored. The default is to fail, so a
 *   caller passing `{"name": "...", "debug": true}` would get a 400 for a field the contract told them was
 *   allowed to be there.
 * - `explicitNulls` — §5.2 shows `"description": null` rather than an omitted field, and §5.6 needs
 *   `"min": null` to be visible. Keeping the default makes the absence explicit and visible in a diff.
 * - `encodeDefaults` — an aggregate with `count: 0` must print the zero, not omit the field because zero
 *   happens to equal the default. The client reads `count` from the body; a missing key would be a bug.
 */
val ApiJson: Json = Json {
    ignoreUnknownKeys = true
    explicitNulls = true
    encodeDefaults = true
}
