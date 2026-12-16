package com.tvxuetang.parent

/**
 * 常见国内电视 / TV Box / Projector仪开启无线 ADB（TCP 5555）的三步速查指南。
 */
object BrandGuides {
    data class Guide(
        val id: String,
        val brand: String,
        val steps: List<String>,
        val tip: String
    )

    val ALL: List<Guide> = listOf(
        Guide(
            id = "xiaomi",
            brand = "Xiaomi / Redmi",
            steps = listOf(
                "Settings → About → tap Build Number 7 times",
                "Account & Security → enable 'Unknown sources' and 'ADB debugging'"
            ),
            tip = ""
        ),
        Guide(
            id = "tcl",
            brand = "TCL / Thunderbird",
            steps = listOf(
                "Settings → About → tap Build Number to enable Developer Options",
                "Developer Options → enable 'Network ADB debugging'"
            ),
            tip = ""
        ),
        Guide(
            id = "hisense",
            brand = "Hisense / Vidda",
            steps = listOf(
                "Settings → About → tap OK repeatedly",
                "Developer Options → enable 'ADB debugging'"
            ),
            tip = ""
        ),
        Guide(
            id = "skyworth",
            brand = "Skyworth / Coocaa",
            steps = listOf(
                "Settings → System Info → tap OK 7 times",
                "Enable 'ADB debugging'"
            ),
            tip = ""
        ),
        Guide(
            id = "sony",
            brand = "Sony",
            steps = listOf(
                "Settings → About → tap System Version 7 times",
                "Developer Options → enable 'USB debugging'"
            ),
            tip = ""
        ),
        Guide(
            id = "box",
            brand = "TV Box / Projector",
            steps = listOf(
                "Settings → About → tap Build Number",
                "Developer Options → enable 'ADB / network debugging'"
            ),
            tip = ""
        ),
        Guide(
            id = "phone",
            brand = "Phone / Tablet",
            steps = listOf(
                "Developer Options → enable 'Wireless debugging', note IP:port",
                "Enter IP:port below (for port 5555 just enter the IP)"
            ),
            tip = ""
        )
    )
}
