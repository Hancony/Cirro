package com.nevoit.material.core.utility

import android.app.Activity

fun Activity.clearBackground() {
    window.setBackgroundDrawable(null)
}