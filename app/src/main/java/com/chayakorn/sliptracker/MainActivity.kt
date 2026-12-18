package com.chayakorn.sliptracker

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.compose.rememberNavController
import com.chayakorn.sliptracker.ui.AppLockViewModel
import com.chayakorn.sliptracker.ui.AppNavHost
import com.chayakorn.sliptracker.ui.LockContent
import com.chayakorn.sliptracker.ui.LockState
import com.chayakorn.sliptracker.ui.Routes
import com.chayakorn.sliptracker.ui.canUseAppLock
import com.chayakorn.sliptracker.ui.isAuthUnavailableError
import com.chayakorn.sliptracker.ui.showAppLockPrompt
import com.chayakorn.sliptracker.ui.theme.SlipTrackerTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch

/**
 * Activity = "หน้าต่าง" หนึ่งหน้าของแอป ระบบจะเรียก onCreate() ตอนเปิดแอป
 * ใช้ FragmentActivity เพราะ BiometricPrompt ต้องอาศัย FragmentActivity ในการจัดการหน้าต่างยืนยันตัวตน (F7)
 *
 * @AndroidEntryPoint (D1) = ให้ Hilt สร้างและฉีด ViewModel ให้หน้าจอใน Activity นี้ได้
 * Activity ทำหน้าที่แค่ "ที่วาง" หน้าจอและประตูล็อกแอป ส่วนการสลับหน้าอยู่ใน ui/AppNavHost.kt
 */
@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    private val appLockViewModel: AppLockViewModel by viewModels()

    /** แตะ widget ตอนแอปเปิดค้างอยู่ (F8): รอกลับหน้าแรกเมื่อปลดล็อกแล้ว */
    private var openHomeRequested by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()  // ให้แอปวาดเต็มจอ รวมถึงใต้แถบสถานะด้านบน

        // เปิดซ่อนเนื้อหาในหน้าแอปล่าสุดตลอดเวลาที่เปิดฟีเจอร์ล็อกแอป
        // เพราะระบบจะจับภาพตัวอย่างหน้าแอปล่าสุดตอนผู้ใช้สลับออกจากแอปขณะที่หน้าจอยังปลดล็อกอยู่
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                appLockViewModel.lockEnabled.collect { enabled ->
                    applyRecentsProtection(enabled)
                }
            }
        }

        setContent {
            SlipTrackerTheme {
                // ยก navController และ snackbarHostState ไว้เหนือประตูล็อก
                // เพื่อรักษา back stack เดิมไว้เมื่อหน้าล็อกขึ้นมาแทนที่หน้าจอชั่วคราว
                val navController = rememberNavController()
                val snackbarHostState = remember { SnackbarHostState() }
                val lockState by appLockViewModel.state.collectAsStateWithLifecycle()

                val lifecycleOwner = LocalLifecycleOwner.current
                val lifecycleState by lifecycleOwner.lifecycle.currentStateAsState()
                var promptShownForCurrentLock by rememberSaveable { mutableStateOf(false) }

                LaunchedEffect(lockState, lifecycleState) {
                    when {
                        lockState != LockState.LOCKED -> promptShownForCurrentLock = false
                        lifecycleState.isAtLeast(Lifecycle.State.RESUMED) && !promptShownForCurrentLock -> {
                            promptShownForCurrentLock = true
                            requestUnlock()
                        }
                    }
                }

                LaunchedEffect(lockState, openHomeRequested) {
                    if (lockState == LockState.UNLOCKED && openHomeRequested) {
                        openHomeRequested = false
                        // กำลังกรอกข้อมูลค้างอยู่ ไม่ดึงออก เพราะสิ่งที่กรอกและคิวสลิปที่เหลือจะหาย
                        val route = navController.currentDestination?.route
                        if (route != Routes.ADD_SLIP && route != Routes.EDIT) {
                            navController.popBackStack(Routes.HOME, inclusive = false)
                        }
                    }
                }

                LaunchedEffect(lockState, snackbarHostState) {
                    if (lockState == LockState.UNLOCKED) {
                        appLockViewModel.message.collect { msg ->
                            if (msg != null) {
                                appLockViewModel.consumeMessage()
                                snackbarHostState.showSnackbar(msg)
                            }
                        }
                    }
                }

                when (lockState) {
                    LockState.CHECKING -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.background),
                        )
                    }

                    LockState.LOCKED -> {
                        LockContent(onUnlockClick = ::requestUnlock)
                    }

                    LockState.UNLOCKED -> {
                        // Scaffold = โครงหน้าจอมาตรฐาน innerPadding = ระยะที่ต้องเว้นไม่ให้ทับแถบสถานะ
                        Scaffold(
                            modifier = Modifier.fillMaxSize(),
                            snackbarHost = { SnackbarHost(snackbarHostState) },
                        ) { innerPadding ->
                            AppNavHost(
                                snackbarHostState = snackbarHostState,
                                modifier = Modifier.padding(innerPadding),
                                navController = navController,
                            )
                        }
                    }
                }
            }
        }
    }

    /** ระบบเรียกแทน onCreate เมื่อแอปเปิดค้างอยู่แล้ว และ intent ขอให้ใช้หน้าต่างเดิม */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == ACTION_OPEN_HOME) openHomeRequested = true
    }

    override fun onStart() {
        super.onStart()
        appLockViewModel.onAppForegrounded(System.currentTimeMillis())
    }

    override fun onStop() {
        appLockViewModel.onAppBackgrounded(System.currentTimeMillis())
        super.onStop()
    }

    private fun requestUnlock() {
        if (!canUseAppLock(this)) {
            appLockViewModel.onAuthUnavailable()
            return
        }
        showAppLockPrompt(
            activity = this,
            title = "ปลดล็อก Slip Tracker",
            subtitle = "ใช้ลายนิ้วมือหรือรหัสหน้าจอของเครื่อง",
            onSuccess = { appLockViewModel.onUnlockSucceeded() },
            onError = { code, _ ->
                if (isAuthUnavailableError(code) && !canUseAppLock(this)) {
                    appLockViewModel.onAuthUnavailable()
                }
            },
        )
    }

    private fun applyRecentsProtection(enabled: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            setRecentsScreenshotEnabled(!enabled)
        } else if (enabled) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    companion object {
        /** action ของ intent จาก widget (F8): เปิดแอปที่หน้าแรก */
        const val ACTION_OPEN_HOME = "com.chayakorn.sliptracker.action.OPEN_HOME"
    }
}
