package su.nightexpress.excellentcrates.keys.balance;

import org.jspecify.annotations.NullMarked;

import su.nightexpress.engine1.action.ActionReason;

@NullMarked
public enum KeyBalanceReason implements ActionReason {
    /** Given, but some or all of the keys wait as unclaimed. The player has been told what came and what waits. */
    WAITING
}
