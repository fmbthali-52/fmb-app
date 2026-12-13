package com.fmb.thali

import android.app.Application
import com.fmb.thali.cloud.CloudApiClient
import com.fmb.thali.cloud.CloudAuthStore
import com.fmb.thali.data.SqliteTiffinRepository
import com.fmb.thali.data.TiffinDatabaseHelper
import com.fmb.thali.data.TiffinRepository

class FmbThaliApplication : Application() {
  val tiffinRepository: TiffinRepository by lazy {
    SqliteTiffinRepository(TiffinDatabaseHelper(applicationContext))
  }

  val cloudAuthStore: CloudAuthStore by lazy {
    CloudAuthStore(applicationContext)
  }

  val cloudApiClient: CloudApiClient by lazy {
    CloudApiClient()
  }
}
