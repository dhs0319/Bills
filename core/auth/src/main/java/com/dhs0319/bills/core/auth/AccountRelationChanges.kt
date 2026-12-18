package com.dhs0319.bills.core.auth

import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AccountRelationChanges @Inject constructor() {
    private val counter = AtomicLong()
    val revision: Long get() = counter.get()

    fun markChanged() {
        counter.incrementAndGet()
    }
}
