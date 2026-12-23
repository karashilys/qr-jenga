package io.github.karashilys.qrjenga;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.UUID;

/** {@code /qrjenga}(エイリアス {@code /qj})のサブコマンド。 */
public final class QrJengaCommand {

    private final StageService stage;
    private final GameSession session;
    private final GameListener listener;
    private final Messages messages;

    /**
     * @param stage ステージ
     * @param session ゲーム進行
     * @param listener リスナー(状態の初期化に使う)
     * @param messages 文面
     */
    public QrJengaCommand(StageService stage, GameSession session, GameListener listener, Messages messages) {
        this.stage = stage;
        this.session = session;
        this.listener = listener;
        this.messages = messages;
    }

    /** @return 登録するコマンドのルート */
    public LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal("qrjenga")
                .then(Commands.literal("create").requires(QrJengaCommand::isOp)
                        .executes(ctx -> create(ctx, null))
                        .then(Commands.argument("text", StringArgumentType.greedyString())
                                .executes(ctx -> create(ctx, StringArgumentType.getString(ctx, "text")))))
                .then(Commands.literal("start").requires(QrJengaCommand::isOp)
                        .executes(ctx -> run(ctx, () -> {
                            session.start();
                            listener.reset();
                        })))
                .then(Commands.literal("ok").executes(ctx -> vote(ctx, true)))
                .then(Commands.literal("ng").executes(ctx -> vote(ctx, false)))
                .then(Commands.literal("out").requires(QrJengaCommand::isOp)
                        .executes(ctx -> run(ctx, session::forceOut)))
                .then(Commands.literal("safe").requires(QrJengaCommand::isOp)
                        .executes(ctx -> run(ctx, session::forceSafe)))
                .then(Commands.literal("stop").requires(QrJengaCommand::isOp)
                        .executes(ctx -> run(ctx, () -> {
                            session.stop();
                            listener.reset();
                        })));
    }

    private static boolean isOp(CommandSourceStack source) {
        return source.getSender().isOp();
    }

    private int create(CommandContext<CommandSourceStack> ctx, String text) {
        CommandSender sender = ctx.getSource().getSender();
        return run(ctx, () -> {
            if (session.isRunning()) {
                throw new GameException(MessageKey.ERROR_CREATE_IN_GAME);
            }
            stage.create(ctx.getSource().getLocation(), text);
            session.stageCreated();
            sender.sendMessage(messages.get(MessageKey.CREATE_DONE));
        });
    }

    private int vote(CommandContext<CommandSourceStack> ctx, boolean ok) {
        CommandSender sender = ctx.getSource().getSender();
        if (!(sender instanceof Player player)) {
            return fail(sender, MessageKey.VOTE_PLAYERS_ONLY);
        }
        UUID id = player.getUniqueId();
        return switch (session.vote(id, ok)) {
            case ACCEPTED -> 1;
            case NOT_JUDGING -> fail(sender, MessageKey.VOTE_NOT_JUDGING);
            case NOT_PARTICIPANT -> fail(sender, MessageKey.VOTE_NOT_PARTICIPANT);
            case IS_BREAKER -> fail(sender, MessageKey.VOTE_IS_BREAKER);
        };
    }

    private int run(CommandContext<CommandSourceStack> ctx, Action action) {
        try {
            action.run();
            return 1;
        } catch (GameException e) {
            ctx.getSource().getSender().sendMessage(messages.get(e));
            return 0;
        }
    }

    private int fail(CommandSender sender, MessageKey key) {
        sender.sendMessage(messages.get(key));
        return 0;
    }

    /** 例外を投げうる操作。 */
    @FunctionalInterface
    private interface Action {
        void run() throws GameException;
    }
}
