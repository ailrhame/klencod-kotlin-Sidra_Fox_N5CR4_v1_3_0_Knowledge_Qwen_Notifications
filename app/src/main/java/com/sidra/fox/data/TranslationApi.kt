package com.sidra.fox.data

import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Query

data class TranslationEnvelope(val responseData: TranslationData?)
data class TranslationData(val translatedText: String?)

interface MyMemoryService {
    @GET("get")
    suspend fun translate(
        @Query("q") text: String,
        @Query("langpair") languagePair: String = "ar|en"
    ): TranslationEnvelope
}

object TranslationClient {
    val service: MyMemoryService by lazy {
        Retrofit.Builder()
            .baseUrl("https://api.mymemory.translated.net/")
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(MyMemoryService::class.java)
    }
}
