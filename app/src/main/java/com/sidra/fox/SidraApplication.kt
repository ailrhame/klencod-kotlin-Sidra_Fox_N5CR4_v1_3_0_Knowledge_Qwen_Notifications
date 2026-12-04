package com.sidra.fox

import android.app.Application
import com.sidra.fox.data.SidraDatabase
import com.sidra.fox.data.SidraRepository
import com.sidra.fox.data.ReminderScheduler
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader

class SidraApplication : Application() {
    val database by lazy { SidraDatabase.get(this) }
    val repository by lazy { SidraRepository(this, database.dao()) }

    override fun onCreate() {
        super.onCreate()
        PDFBoxResourceLoader.init(applicationContext)
        ReminderScheduler.ensureChannel(applicationContext)
    }
}
