package com.thomas0maged.relay.ai

import android.content.Context
import com.thomas0maged.relay.BuildConfig
import com.thomas0maged.relay.data.Prefs

object BrainFactory {

    const val GEMINI = "gemini"
    const val GROQ = "groq"
    const val CLOUDFLARE = "cloudflare"

    fun labels(): Map<String, String> = mapOf(
        GEMINI to "Gemini",
        GROQ to "Groq",
        CLOUDFLARE to "Cloudflare"
    )

    /** Order the user set, defaulting to the free-tier order Gemini, Groq, Cloudflare. */
    fun order(ctx: Context): List<String> {
        val saved = Prefs.get(ctx, "provider.order", "")
        val list = saved.split(",").map { it.trim() }.filter { labels().containsKey(it) }
        return if (list.isEmpty()) listOf(GEMINI, GROQ, CLOUDFLARE) else list
    }

    fun key(ctx: Context, provider: String): String {
        // Keys live in the Keystore-backed vault; a plaintext key from an older build is
        // moved in once and removed. See lift/PROVENANCE.md.
        val vault = com.thomas0maged.relay.security.KeyVault(ctx)
        val sealed = vault.get(provider)
        if (!sealed.isNullOrBlank()) return sealed
        val stored = Prefs.get(ctx, "key." + provider, "")
        if (stored.isNotBlank()) {
            vault.save(provider, stored)
            Prefs.put(ctx, "key." + provider, "")
            return stored
        }
        return when (provider) {
            GEMINI -> BuildConfig.GEMINI_KEY
            GROQ -> BuildConfig.GROQ_KEY
            CLOUDFLARE -> BuildConfig.CF_TOKEN
            else -> ""
        }
    }

    fun account(ctx: Context): String {
        val stored = Prefs.get(ctx, "cf.account", "")
        return if (stored.isNotBlank()) stored else BuildConfig.CF_ACCOUNT
    }

    fun model(ctx: Context, provider: String): String {
        val stored = Prefs.get(ctx, "model." + provider, "")
        if (stored.isNotBlank()) return stored
        return when (provider) {
            GEMINI -> "gemini-2.5-flash"
            GROQ -> "llama-3.3-70b-versatile"
            CLOUDFLARE -> "@cf/meta/llama-3.1-8b-instruct"
            else -> ""
        }
    }

    fun brain(ctx: Context): Brain {
        val providers = order(ctx).mapNotNull { id ->
            when (id) {
                GEMINI -> GeminiProvider(keyProvider = { key(ctx, GEMINI) }, model = model(ctx, GEMINI))
                GROQ -> GroqProvider(keyProvider = { key(ctx, GROQ) }, model = model(ctx, GROQ))
                CLOUDFLARE -> CloudflareProvider(
                    accountProvider = { account(ctx) },
                    keyProvider = { key(ctx, CLOUDFLARE) },
                    model = model(ctx, CLOUDFLARE)
                )
                else -> null
            }
        }
        return Brain(providers)
    }


    /** One provider only, so a Test button on a card tests that card and nothing else. */
    fun brainFor(ctx: Context, id: String): Brain = Brain(
        listOfNotNull(
            when (id) {
                GEMINI -> GeminiProvider(keyProvider = { key(ctx, GEMINI) }, model = model(ctx, GEMINI))
                GROQ -> GroqProvider(keyProvider = { key(ctx, GROQ) }, model = model(ctx, GROQ))
                CLOUDFLARE -> CloudflareProvider(
                    accountProvider = { account(ctx) },
                    keyProvider = { key(ctx, CLOUDFLARE) },
                    model = model(ctx, CLOUDFLARE)
                )
                else -> null
            }
        )
    )

    fun hasKey(ctx: Context, provider: String): Boolean = key(ctx, provider).isNotBlank()
}
