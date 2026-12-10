# The dispatch half of the tool layer

93 of the 95 keyless public APIs in `dispatch-tools.json` are now tools the agent loop can call,
one row per tool, named `api_<id>`. The other two are in the file and not offered (see "Held").
Nothing in the loop was changed: `AgentLoop` already maps a tool name to
`suspend (String) -> String` and prints every description in its system prompt, so this only hands
it a bigger map.

    app/src/main/assets/dispatch-tools.json          the file, byte-identical to the one the
                                                     rows were built from (sha256 962e9f09...)
    app/src/main/java/com/thomas0maged/relay/data/dispatch/
        ApiTool.kt          one row as a tool, and the description the model picks it by
        DispatchUrl.kt      argument check, percent-encoding, the URL
        DispatchShape.kt    what a response is allowed to cost a prompt
        DispatchGuard.kt    the dispatcher's own rate limits and the response cache
        DispatchRunner.kt   one call: guard, request, status, shape
        DispatchRegistry.kt the map and the descriptions handed to the loop
    app/src/test/java/com/thomas0maged/relay/DispatchToolsTest.kt   24 tests, no network
    ChatViewModel.kt        two additions: `tools.putAll(dispatch.tools())` and the descriptions

## What the model sees

Each tool's line in the system prompt is the row's own description, its arguments with types
(`name:type`, `?` for optional), and one worked input built from the row's examples:

    api_7timer: Weather forecast for a coordinate, as forecast periods for that latitude and
    longitude. args: lon:number, lat:number, product:string, output:string.
    input = {"lon":23.09,"lat":23.09,"product":"astro","output":"xml"}

The whole dispatch half costs 12,349 characters in every agent prompt. That is the price of 93
selectable tools and it is asserted in a test (`thePromptCostOfTheDispatchHalfIsKnown`) so a future
edit cannot double it quietly.

## The three facts that constrained the build

**1. Five rows were plain `http://`.** All five answer the same over https on the same path, so the
catalog raises the scheme at load and nothing allows cleartext. No `networkSecurityConfig`, no
manifest change, no exception for five hosts. Each was re-called through the dispatcher over https
on 2026-12-10 and compared with its http body:

| row | https | body against http |
| --- | --- | --- |
| 7timer | 200 | identical, byte for byte |
| bank_of_russia | 200 | identical, byte for byte |
| mygene_info | 200 | identical except the `took` milliseconds field |
| guerrilla_mail | 200 | same JSON shape (`email_addr`, `alias`, `sid_token`); the address itself is random per call, so no two bodies match |
| open_government_ireland | 200 | identical after its 301 to https |

`DispatchUrl.build` refuses any URL that is not https, so a future row cannot reintroduce
cleartext by accident.

**2. 55 rows publish no rate limit at all** (the brief says 57; the file's own
`rate_limit_quote` says "no rate limit published" on 55 rows, and the other 40 each name a
number). Unknown is not permission, so the dispatcher keeps its own ceiling:

- one call per tool per 10 seconds
- 50 calls per tool per day
- 30 calls in any ten minutes across all tools
- a response is reused for ten minutes instead of re-requested

Those numbers sit under every limit the file does publish: the tightest per-minute limits are
goldprice_dev and exchangerate_dev at 10/minute, the tightest daily limits are postalcodecheck,
areacodecheck and cardbincheck at 100/day, and Open Library publishes 1 request a second. A refusal
comes back to the model as `RATE LIMITED: … Wait Ns … Do not retry in this turn`, never as a
silent empty answer.

**3. Datamuse and Daleelak are not a foundation.** Both stay in the file and are held out of the
model's list: Datamuse needs a key from 2027-02-01 and the rule is no keys, Daleelak answers with
numbers and ids and no labels, so any sentence built on it would be a guess. A call to a held row
is refused with the reason. Flip `DispatchCatalog.HOLDS` to offer them.

## What one call does

1. `DispatchUrl.args` reads the model's input as a JSON object (a single-argument tool also accepts
   a bare value), checks every value against the row's type, and names a missing argument with its
   type and example.
2. `DispatchUrl.build` fills path placeholders and appends query parameters, percent-encoding every
   value with RFC 3986 unreserved rules (a space is `%20`, not `+`).
3. `DispatchGuard` answers from the cache, or refuses with the wait.
4. `httpGet` sends one GET, 15 s connect / 20 s read, capped at 2 MB, with a named User-Agent, and
   decodes the body with the charset the server declares (the Bank of Russia is windows-1251 and
   would otherwise arrive as question marks).
5. A 401/403 buries the tool with its reason and it is not retried; any other non-2xx becomes an
   `ERROR:` observation.
6. `DispatchShape` trims the body to 6,000 characters and keeps the shape: JSON stays valid JSON,
   the longest list loses its tail and gains `_dispatch_trimmed` (path, kept, dropped), a top-level
   list past ten items is wrapped with its total, XML loses its comments and indentation.

## Proved live, on 2026-12-10, through this code

Run with the real catalog, the real guard and the real HTTP path (the JVM harness is not part of
the patch; the same classes are what the app compiles):

| row | why it was chosen | what came back |
| --- | --- | --- |
| `api_7timer` | required numeric parameters | 200, 5,359 bytes → 4,682-char observation: `product`, `init` and 24 forecast periods with `temp2m`, `cloudcover`, `wind10m` |
| `api_czech_national_bank` | XML | 200, 2,404 bytes → 2,369 chars of flattened XML with `datum="09.12.2026"` and 31 `<radek>` currency rows, diacritics intact |
| `api_uk_bank_holidays` | no parameters at all | 200, 19,962 bytes → 5,987 chars, still valid JSON, three divisions, `_dispatch_trimmed` says england-and-wales.events kept 22 of 26 |
| `api_open_library` | a list to pick from | 200, 5,035 bytes → 3 `docs`, each with `title`, `author_name` and a `/works/OL…W` key, plus `numFound: 469` |
| `api_dogs` | a response that must be trimmed | 200, 202,814 bytes → `[trimmed data: kept 1 of 30]` then the first breed record, cut at 6,000 chars |

Twelve more rows were called once each through the same code, on the same day, to check that the
five proofs were not a lucky shape: country, zippopotam_us, openholidays_api, nobel_prize,
crossref_metadata_search, coinpaprika, binlist, launch_library_2, dailymed, open_topo_data, latlng,
timezones. All twelve answered 200. Between them they cover two path parameters in one template,
a comma and a slash and a colon and a negative number percent-encoded in a query, integer
arguments, optional arguments left out, a top-level list wrapped as `{"total_items":20,"showing":10}`
and a record list trimmed to one item with the drop stated. That is 17 of the 93 called live, not
93: the other 76 are unproved, and the file's own `example_call` is the only evidence they answer.

## Held, and what is still open

- Two rows held, listed above. 93 offered.
- `ChatScreen.toolRows` lists the six built-ins and then one row for the public APIs with their
  count, in Arabic and English (`Public APIs (93)` / `واجهات API عامة (93)`), instead of ninety-three
  rows. The number is `PUBLIC_API_TOOLS`, and `DispatchToolsTest` pins the offered count at 93, so a
  change to the catalog fails the build rather than leaving the screen lying.
- `AgentEnvelope.parse` needs the exact name, so a model that calls `7timer` instead of
  `api_7timer` gets one correction. Teaching it the prefix is a change to the loop, which this
  patch does not make.
- To turn the dispatch half off, delete the asset: `dispatchRegistry()` returns null on a missing
  file and the app is exactly what it was.
