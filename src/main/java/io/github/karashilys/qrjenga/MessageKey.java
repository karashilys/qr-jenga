package io.github.karashilys.qrjenga;

/** messages.yml のキーの一覧。文面そのものは messages.yml に書く。 */
public enum MessageKey {
    PREFIX("prefix"),

    TURN_SELF("turn.self"),
    TURN_ACTIONBAR("turn.actionbar"),
    TURN_OTHERS("turn.others"),

    JUDGING_BROKEN("judging.broken"),
    JUDGING_WAITING("judging.waiting"),
    JUDGING_PROMPT("judging.prompt"),
    JUDGING_OK_BUTTON("judging.ok-button"),
    JUDGING_NG_BUTTON("judging.ng-button"),

    VOTE_REPORTED_OK("vote.reported-ok"),
    VOTE_REPORTED_NG("vote.reported-ng"),
    VOTE_CHANGED_OK("vote.changed-ok"),
    VOTE_CHANGED_NG("vote.changed-ng"),
    VOTE_PROGRESS("vote.progress"),
    VOTE_NOT_JUDGING("vote.not-judging"),
    VOTE_NOT_PARTICIPANT("vote.not-participant"),
    VOTE_IS_BREAKER("vote.is-breaker"),
    VOTE_PLAYERS_ONLY("vote.players-only"),

    RESULT_SAFE("result.safe"),
    RESULT_SAFE_NO_NEXT("result.safe-no-next"),
    RESULT_OUT("result.out"),
    RESULT_OUT_TITLE("result.out-title"),
    RESULT_OUT_SUBTITLE("result.out-subtitle"),
    RESULT_DEATH_MESSAGE("result.death-message"),
    RESULT_MATCH_ENDED("result.match-ended"),
    RESULT_WON("result.won"),
    RESULT_WON_TITLE("result.won-title"),
    RESULT_WON_SUBTITLE("result.won-subtitle"),
    RESULT_NO_WINNER("result.no-winner"),

    GAME_STOPPED("game.stopped"),
    CREATE_DONE("create.done"),
    ITEM_PICKAXE("item.pickaxe"),

    ERROR_CREATE_IN_GAME("error.create-in-game"),
    ERROR_NO_STAGE("error.no-stage"),
    ERROR_ALREADY_RUNNING("error.already-running"),
    ERROR_NOT_ENOUGH_PLAYERS("error.not-enough-players"),
    ERROR_NOT_STARTED("error.not-started"),
    ERROR_NOT_JUDGING("error.not-judging"),
    ERROR_TEXTS_EMPTY("error.texts-empty"),
    ERROR_TEXT_TOO_LARGE("error.text-too-large"),
    ERROR_TEXT_UNENCODABLE("error.text-unencodable"),
    ERROR_NO_STRUCTURE("error.no-structure"),
    ERROR_STRUCTURE_UNREADABLE("error.structure-unreadable"),
    ERROR_OUT_OF_HEIGHT("error.out-of-height"),
    ERROR_QR_FAILED("error.qr-failed");

    private final String path;

    MessageKey(String path) {
        this.path = path;
    }

    /** @return messages.yml でのキー(例: turn.self) */
    public String path() {
        return path;
    }
}
