package com.chayakorn.sliptracker.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument

/**
 * ชื่อหน้าจอ (route) ทั้งหมดของแอป
 * route เป็น "ที่อยู่" ของหน้า คล้าย URL ของเว็บ เช่น "edit/5" = หน้าแก้ไขรายการ id 5
 */
object Routes {
    const val HOME = "home"
    const val ADD_SLIP = "add"
    const val MONTH = "month"
    const val DATA = "data"  // สำรอง / ส่งออก / กู้คืน (C1)
    const val EDIT = "edit/{${EditViewModel.ARG_ID}}"  // {id} = ส่วนที่เปลี่ยนได้ (argument)

    fun edit(id: Long) = "edit/$id"
}

/** key สำหรับส่งข้อความผลกลับไปให้หน้าก่อนหน้า */
private const val RESULT_MESSAGE = "result_message"

/**
 * NavHost = "กรอบ" ที่สลับหน้าจอตาม route ปัจจุบัน
 * NavController = ตัวควบคุมการเปลี่ยนหน้า: navigate() = ไปหน้าใหม่, popBackStack() = ย้อนกลับ
 *
 * หน้าจอเรียงซ้อนกันเป็น "back stack" (เหมือนกองจาน) ปุ่ม back ของเครื่องจะย้อนกลับให้อัตโนมัติ
 *   home → add → (บันทึก) → กลับมา home
 *   home → month → edit/5 → (ลบ) → กลับมา month
 */
@Composable
fun AppNavHost(modifier: Modifier = Modifier) {
    val navController = rememberNavController()

    NavHost(
        navController = navController,
        startDestination = Routes.HOME,
        modifier = modifier,
    ) {
        composable(Routes.HOME) { entry ->
            // ข้อความผลจากหน้าที่เพิ่งปิด (เช่น "บันทึกแล้ว ...") เก็บอยู่ใน savedStateHandle ของหน้านี้
            val message by entry.savedStateHandle
                .getStateFlow<String?>(RESULT_MESSAGE, null)
                .collectAsStateWithLifecycle()

            HomeScreen(
                message = message,
                onAddSlipClick = { navController.navigate(Routes.ADD_SLIP) },
                onMonthClick = { navController.navigate(Routes.MONTH) },
                onDataClick = { navController.navigate(Routes.DATA) },
                onTransactionClick = { id -> navController.navigate(Routes.edit(id)) },
            )
        }

        composable(Routes.ADD_SLIP) {
            AddSlipScreen(onFinished = { message -> navController.finishWith(message) })
        }

        composable(Routes.DATA) {
            DataScreen(onBack = { navController.popBackStack() })
        }

        composable(Routes.MONTH) {
            MonthScreen(
                onBack = { navController.popBackStack() },
                onTransactionClick = { id -> navController.navigate(Routes.edit(id)) },
            )
        }

        composable(
            route = Routes.EDIT,
            // บอกชนิดของ argument: id เป็นตัวเลข Long (Navigation จะแปลงจากข้อความใน route ให้)
            arguments = listOf(navArgument(EditViewModel.ARG_ID) { type = NavType.LongType }),
        ) {
            EditScreen(
                onDone = { message -> navController.finishWith(message) },
                onBack = { navController.popBackStack() },
            )
        }
    }
}

/**
 * ปิดหน้าปัจจุบัน และฝากข้อความไว้ให้หน้าก่อนหน้า
 * (ฟังก์ชันแบบนี้เรียกว่า extension function: เพิ่ม method ให้คลาสที่เราไม่ได้เขียนเองได้ เหมือน extension method ใน C#)
 */
private fun NavController.finishWith(message: String?) {
    previousBackStackEntry?.savedStateHandle?.set(RESULT_MESSAGE, message)
    popBackStack()
}
