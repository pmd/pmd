class Check {
    fun validate(d: java.util.Date) {
        if (d.before(java.util.Date())) throw RuntimeException(
            "expired"
        )
    }

    fun println(d: java.util.Date) {
        if (d.before(java.util.Date())) println(
            "expired"
        )
    }
}
