package com.chayakorn.sliptracker.ui

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import java.time.LocalDate
import java.time.YearMonth

/**
 * ชื่อหน้าจอ (route) ทั้งหมดของแอป
 * route เป็น "ที่อยู่" ของหน้า คล้าย URL ของเว็บ เช่น "edit/5" = หน้าแก้ไขรายการ id 5
 */
object Routes {
    const val HOME = "home"
    const val ADD_SLIP = "add"
    const val MONTH = "month?ym={${MonthViewModel.ARG_YM}}"
    const val YEAR = "year/{${YearViewModel.ARG_YEAR}}"
    const val DATA = "data"  // สำรอง / ส่งออก / กู้คืน (C1)
    const val CATEGORIES = "categories"  // จัดการหมวดเอง (F4)
    const val RECURRING = "recurring"  // รายจ่ายประจำ (F9)
    const val UNCATEGORIZED = "uncategorized"  // รายการรอเลือกหมวด (E1)
    const val SEARCH = "search?from={${SearchViewModel.ARG_FROM}}&to={${SearchViewModel.ARG_TO}}"  // ค้นหา/กรอง (F2)
    const val EDIT = "edit/{${EditViewModel.ARG_ID}}"  // {id} = ส่วนที่เปลี่ยนได้ (argument)

    fun month(ym: YearMonth? = null): String =
        if (ym == null) "month" else "month?${MonthViewModel.ARG_YM}=$ym"

    fun year(y: Int): String = "year/$y"

    fun search(from: LocalDate? = null, to: LocalDate? = null): String = buildString {
        append("search")
        val params = listOfNotNull(
            from?.let { "${SearchViewModel.ARG_FROM}=$it" },
            to?.let { "${SearchViewModel.ARG_TO}=$it" },
        )
        if (params.isNotEmpty()) append("?").append(params.joinToString("&"))
    }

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
fun AppNavHost(
    snackbarHostState: SnackbarHostState,
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController(),
    // ViewModel ที่ขอ "นอก" NavHost = ผูกกับ Activity อยู่ได้ตลอดไม่ว่าจะเปลี่ยนไปหน้าไหน
    appViewModel: AppViewModel = hiltViewModel(),
) {
    // coroutine scope ที่อยู่ตราบเท่าที่ AppNavHost ยังแสดงอยู่ ใช้รอผลของ Snackbar
    val scope = rememberCoroutineScope()

    /**
     * หลังลบ (B4): ปิดหน้าแก้ไข แล้วแสดง Snackbar "ลบแล้ว [เลิกทำ]" ที่หน้าก่อนหน้า
     * showSnackbar() เป็น suspend fun: รอจนผู้ใช้กดปุ่ม หรือ Snackbar หมดเวลา แล้วคืนผลว่าเกิดอะไรขึ้น
     */
    fun onDeleted(message: String) {
        navController.popBackStack()
        scope.launch {
            val result = try {
                snackbarHostState.showSnackbar(
                    message = message,
                    actionLabel = "เลิกทำ",
                    duration = SnackbarDuration.Long,  // ราว 10 วินาที
                )
            } catch (e: CancellationException) {
                // เช่น หมุนจอระหว่างรอ: Snackbar หายไปโดยไม่ได้เลือก ถือว่ายืนยันการลบ
                appViewModel.commitDelete()
                throw e
            }
            if (result == SnackbarResult.ActionPerformed) {
                appViewModel.undoDelete { ok ->
                    scope.launch { snackbarHostState.showSnackbar(if (ok) "กู้คืนรายการแล้ว" else "กู้คืนไม่สำเร็จ") }
                }
            } else {
                appViewModel.commitDelete()
            }
        }
    }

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
                onReviewNoAmountSlips = { uris ->
                    appViewModel.setPendingSlips(uris)
                    navController.navigate(Routes.ADD_SLIP)
                },
                onUncategorizedClick = { navController.navigate(Routes.UNCATEGORIZED) },
                onMonthClick = { navController.navigate(Routes.month()) },
                onDataClick = { navController.navigate(Routes.DATA) },
                onTransactionClick = { id -> navController.navigate(Routes.edit(id)) },
                onSearchClick = { navController.navigate(Routes.search()) },
            )
        }

        composable(Routes.UNCATEGORIZED) {
            UncategorizedScreen(
                onBack = { navController.popBackStack() },
                onEditClick = { id -> navController.navigate(Routes.edit(id)) },
            )
        }

        composable(Routes.ADD_SLIP) {
            val initialUris = remember { appViewModel.consumePendingSlips() }
            AddSlipScreen(
                initialUris = initialUris,
                onFinished = { message -> navController.finishWith(message) },
            )
        }

        composable(Routes.DATA) {
            DataScreen(
                onBack = { navController.popBackStack() },
                onManageCategoriesClick = { navController.navigate(Routes.CATEGORIES) },
            )
        }

        composable(Routes.CATEGORIES) {
            CategoryScreen(onBack = { navController.popBackStack() })
        }

        composable(
            route = Routes.MONTH,
            arguments = listOf(
                navArgument(MonthViewModel.ARG_YM) {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
            ),
        ) {
            MonthScreen(
                onBack = { navController.popBackStack() },
                onTransactionClick = { id -> navController.navigate(Routes.edit(id)) },
                onSearchClick = { month ->
                    navController.navigate(Routes.search(from = month.atDay(1), to = month.atEndOfMonth()))
                },
                onYearClick = { year -> navController.navigate(Routes.year(year)) },
                onRecurringClick = { navController.navigate(Routes.RECURRING) },
            )
        }

        composable(Routes.RECURRING) {
            RecurringScreen(onBack = { navController.popBackStack() })
        }

        composable(
            route = Routes.YEAR,
            arguments = listOf(navArgument(YearViewModel.ARG_YEAR) { type = NavType.IntType }),
        ) {
            YearScreen(
                onBack = { navController.popBackStack() },
                onMonthClick = { ym -> navController.navigate(Routes.month(ym)) },
            )
        }

        composable(
            route = Routes.SEARCH,
            arguments = listOf(
                navArgument(SearchViewModel.ARG_FROM) {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
                navArgument(SearchViewModel.ARG_TO) {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
            ),
        ) {
            SearchScreen(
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
                onDeleted = ::onDeleted,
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
