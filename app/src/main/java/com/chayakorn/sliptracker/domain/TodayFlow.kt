package com.chayakorn.sliptracker.domain

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import java.time.LocalDate

/**
 * "วันนี้" ในรูป Flow: เช็กวันที่ทุก 30 วินาที แต่ส่งค่าออกไปเฉพาะตอนวันที่เปลี่ยน
 * ทำไมไม่ใช้ LocalDate.now() ครั้งเดียว? ถ้าเปิดแอปค้างไว้ข้ามเที่ยงคืน หน้าจอจะยังโชว์ยอดของเมื่อวาน
 */
fun todayFlow(): Flow<LocalDate> = flow {
    while (true) {
        emit(LocalDate.now())
        delay(30_000)
    }
}.distinctUntilChanged()
