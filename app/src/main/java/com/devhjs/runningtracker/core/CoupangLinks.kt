package com.devhjs.runningtracker.core

import com.devhjs.runningtracker.domain.affiliate.CoupangCategory
import com.devhjs.runningtracker.domain.affiliate.CoupangLink

internal fun defaultCoupangLink(category: CoupangCategory): CoupangLink = when (category) {
    CoupangCategory.RUNNING_SHOES ->
        CoupangLink(Constants.COUPANG_LINK_RUNNING_SHOES, Constants.COUPANG_IMAGE_RUNNING_SHOES)
    CoupangCategory.GEAR ->
        CoupangLink(Constants.COUPANG_LINK_GEAR, Constants.COUPANG_IMAGE_GEAR)
    CoupangCategory.NUTRITION ->
        CoupangLink(Constants.COUPANG_LINK_NUTRITION, Constants.COUPANG_IMAGE_NUTRITION)
    CoupangCategory.ELECTROLYTE ->
        CoupangLink(Constants.COUPANG_LINK_ELECTROLYTE, Constants.COUPANG_IMAGE_ELECTROLYTE)
    CoupangCategory.SOCKS ->
        CoupangLink(Constants.COUPANG_LINK_SOCKS, Constants.COUPANG_IMAGE_SOCKS)
    CoupangCategory.APPAREL ->
        CoupangLink(Constants.COUPANG_LINK_APPAREL, Constants.COUPANG_IMAGE_APPAREL)
    CoupangCategory.WATCH ->
        CoupangLink(Constants.COUPANG_LINK_WATCH, Constants.COUPANG_IMAGE_WATCH)
}
