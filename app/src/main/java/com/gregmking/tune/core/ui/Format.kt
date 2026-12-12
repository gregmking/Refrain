package com.gregmking.tune.core.ui

import java.text.NumberFormat

private val numbers = NumberFormat.getIntegerInstance()

/** "1 song", "1,204 songs". */
fun count(n: Int, one: String, many: String = one + "s") = "${numbers.format(n)} ${if (n == 1) one else many}"
