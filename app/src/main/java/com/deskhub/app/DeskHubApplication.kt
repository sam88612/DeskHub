package com.deskhub.app

import android.app.Application
import com.deskhub.app.battery.BatteryMonitor
import com.deskhub.app.battery.ChargeRuleEngine
import com.deskhub.app.battery.SmartPlugController
import com.deskhub.app.data.SettingsRepository
import com.deskhub.app.gemini.GeminiApiClient
import com.deskhub.app.photos.GooglePhotosPickerClient
import com.deskhub.app.photos.PhotoRepository
import com.deskhub.app.sensor.AmbientLightMonitor
import com.deskhub.app.update.AppUpdateManager
import com.deskhub.app.weather.DeviceLocationResolver
import com.deskhub.app.weather.WeatherClient

class DeskHubApplication : Application() {
    lateinit var settingsRepository: SettingsRepository
        private set
    lateinit var batteryMonitor: BatteryMonitor
        private set
    lateinit var chargeRuleEngine: ChargeRuleEngine
        private set
    lateinit var smartPlugController: SmartPlugController
        private set
    lateinit var ambientLightMonitor: AmbientLightMonitor
        private set
    lateinit var googlePhotosPickerClient: GooglePhotosPickerClient
        private set
    lateinit var photoRepository: PhotoRepository
        private set
    lateinit var geminiApiClient: GeminiApiClient
        private set
    lateinit var appUpdateManager: AppUpdateManager
        private set
    lateinit var weatherClient: WeatherClient
        private set
    lateinit var deviceLocationResolver: DeviceLocationResolver
        private set

    override fun onCreate() {
        super.onCreate()
        settingsRepository = SettingsRepository(this)
        batteryMonitor = BatteryMonitor(this)
        chargeRuleEngine = ChargeRuleEngine()
        smartPlugController = SmartPlugController()
        ambientLightMonitor = AmbientLightMonitor(this)
        googlePhotosPickerClient = GooglePhotosPickerClient(this)
        photoRepository = PhotoRepository(this, googlePhotosPickerClient)
        geminiApiClient = GeminiApiClient()
        appUpdateManager = AppUpdateManager(this)
        weatherClient = WeatherClient()
        deviceLocationResolver = DeviceLocationResolver(this)
    }
}
