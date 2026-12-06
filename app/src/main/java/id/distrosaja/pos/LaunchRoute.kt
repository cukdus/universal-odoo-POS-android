package id.distrosaja.pos

/**
 * Decides which screen the app opens on, and where a successful
 * login leads — pure Kotlin, no Android dependencies, covered by
 * manual-build/tests/LogicTests.kt.
 *
 * The owner's rule (v0.6.0): company, POS config and printer are
 * chosen ONCE during first setup. On every later open the app goes
 * straight to Login; after login it goes straight to the Cashier
 * when setup is done. Only the password is asked again.
 *
 * Migration: installs from v0.5.x never wrote the onboarding flag,
 * but a saved company + POS config proves setup was completed, so
 * those installs are treated as done instead of being sent back
 * through company/printer selection.
 */
enum class LaunchTarget { ONBOARDING, LOGIN, COMPANY, CASHIER }

object LaunchRoute {

    /** First screen when the app opens (onCreate). */
    fun resolve(serverUrl: String?): LaunchTarget =
        if (serverUrl.isNullOrBlank()) LaunchTarget.ONBOARDING
        else LaunchTarget.LOGIN

    /**
     * Whether first setup is done. The flag is set when the printer
     * screen is confirmed; older installs are migrated by the saved
     * company + POS config.
     */
    fun effectiveOnboardingDone(
        onboardingDone: Boolean,
        companyId: Long,
        posConfigId: Long
    ): Boolean = onboardingDone || (companyId > 0 && posConfigId > 0)

    /** Screen after a successful login. */
    fun afterLogin(
        onboardingDone: Boolean,
        companyId: Long,
        posConfigId: Long
    ): LaunchTarget =
        if (effectiveOnboardingDone(onboardingDone, companyId, posConfigId)) {
            LaunchTarget.CASHIER
        } else {
            LaunchTarget.COMPANY
        }
}
