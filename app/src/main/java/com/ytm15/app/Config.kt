package com.ytm15.app

/** Endpoints carried over from the original web client (app/2015ytm.js, player.js). */
object Config {
    /** Original web build used a CORS proxy in front of Invidious; a native app doesn't need one. */
    const val DEFAULT_INVIDIOUS = "https://inv.nadeko.net/"
    const val YT_API_BASE = "https://yt-api.p.rapidapi.com/"
    const val YT_API_HOST = "yt-api.p.rapidapi.com"
    /** Same RapidAPI key that shipped in the original source. Replace it in Settings > ExpFlags. */
    const val DEFAULT_RAPIDAPI_KEY = "4b0791fe33mshce00ad033774274p196706jsn957349df7a8f"
    const val SUGGEST_URL = "https://api.piped.private.coffee/suggestions?query="
    const val DISLIKE_URL = "https://returnyoutubedislikeapi.com/Votes?videoId="
    const val USER_AGENT = "Mozilla/5.0 (Linux; Android 10; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36"
}
