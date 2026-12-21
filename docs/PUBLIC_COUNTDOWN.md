# Public countdown

Operators and scenario game masters can open the shared Countdown screen with **U**. The key can be changed in Minecraft's Controls menu. Choose a public label, minutes and seconds, or use one of the four presets. A running timer can be stopped or replaced. The display is a vanilla boss bar, including its label and remaining time, for all connected players.

The timer is informational. Use it for time until the next meeting, time for voting, a recess, or the remaining session length. The occupied active-play clock determines progress. Paused/ended play, holds, Building Mode, and the absence of eligible participants hold that clock. Expiry shows zero for approximately five server seconds before hiding the bar. The manager can dismiss the finished timer or start another one. One countdown is shared across the campaign.

The service saves its label, duration and starting active tick in `world/chronicle/public-countdown.bin`. It resumes on a clean restart and clears when preparing a new campaign replay. Unreadable state disables the timer and preserves the file for inspection. Recovery after an abrupt shutdown follows the saved play clock's checkpoint behavior.

Companions can register an additional server-side manager predicate with `CountdownRuntime.allowManager` during initialization. Every change checks the caller's authority and the current timer revision. They can open the same native screen with `CountdownClient.open(parent, label)` and display its live header label with `CountdownClient.buttonTitle()`. Timer mutations are independent of Event execution and the session controller. Expiry Event sources remain a deferred design choice.
