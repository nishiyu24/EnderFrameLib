package com.nishiyu.enderframelib.client;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.api.WebScreenBlockEntity;
import com.nishiyu.enderframelib.client.media.AudioPlace;
import com.nishiyu.enderframelib.client.media.ScreenSpeakers;
import java.util.List;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** 視界に入っていないブロックの画面の音を進める条件（{@link UnseenScreenAudio}。M6f-7H-7。音が進むことはエンジンの試験が見る）。 */
class UnseenScreenAudioTest {
    private static final BlockPos SCREEN = new BlockPos(0, 64, 0);
    private static final String ID = "unseen-screen-audio";

    /** ワールドに置いた画面（セッションとスピーカーだけを持つ）。 */
    private record Screen(String id, List<BlockPos> speakers) implements WebScreenBlockEntity {
        @Override public boolean isMaster() { return true; }
        @Override public BlockPos getScreenMasterPos() { return SCREEN; }
        @Override public Direction getFacing() { return Direction.NORTH; }
        @Override public int getScreenWidth() { return 1; }
        @Override public int getScreenHeight() { return 1; }
        @Override public String getSessionId() { return id; }
        @Override public List<BlockPos> getLinkedSpeakers() { return speakers; }
    }

    private static Function<BlockPos, WebScreenBlockEntity> world(WebScreenBlockEntity screen) {
        return pos -> pos.equals(SCREEN) ? screen : null;
    }

    @AfterEach
    void forget() {
        ScreenSpeakers.clear();
    }

    @Test
    void anUnseenScreenKeepsPlayingOnlyWhereItsSoundReaches() {
        try (UiEventFixture fixture = new UiEventFixture(ID)) {
            fixture.load("<p>screen</p>");
            SessionContext session = ClientWebManager.getSession(ID);
            var world = world(new Screen(ID, List.of()));
            BlockPos near = SCREEN.south(5), far = SCREEN.south(10);
            assertFalse(UnseenScreenAudio.step(session, near, world), "まだ描いていない画面は鳴らさない");

            session.audioPlace(new AudioPlace(true, false, SCREEN));
            assertFalse(UnseenScreenAudio.step(session, near, world), "このフレームに描いた画面は、描いたときに音が進んでいる");
            assertTrue(UnseenScreenAudio.step(session, near, world), "描かれなかった（背を向けた）フレーム");
            assertTrue(UnseenScreenAudio.step(session, near, world), "続くフレームも");
            assertFalse(UnseenScreenAudio.step(session, far, world), "音の届かない距離");
            assertFalse(UnseenScreenAudio.step(session, near, pos -> null), "壊された・読み込まれていない画面");
            assertFalse(UnseenScreenAudio.step(session, near, world(new Screen("other", List.of()))), "別のページに替わった画面");

            session.audioPlace(new AudioPlace(true, true, null));
            UnseenScreenAudio.step(session, near, world);
            assertFalse(UnseenScreenAudio.step(session, near, world), "手のアイテムや GUI の音は、描かれなければ止まる");
        }
    }

    /** 音の聞こえる動画のページは、背を向けたままでも閉じない。以前は 130 秒でページごと閉じ、音楽が止まった（EF4-4）。 */
    @Test
    void aPageThatIsHeardIsNotClosedAsUnused() {
        assertFalse(closedWhileHeard("<video src='efcheck:none.mp4'></video>", 5));
        assertTrue(closedWhileHeard("<p>silent</p>", 5), "鳴らすものが無い");
        assertTrue(closedWhileHeard("<video src='efcheck:none.mp4'></video>", 10), "聞こえない距離");
    }

    private static boolean closedWhileHeard(String html, int distance) {
        try (UiEventFixture fixture = new UiEventFixture(ID)) {
            fixture.load(html);
            SessionContext session = ClientWebManager.getSession(ID);
            SessionTesting.step(session);
            session.audioPlace(new AudioPlace(true, false, SCREEN));
            session.takeUnseenAudio();
            double now = ClientFrameClock.now();
            session.use().drawn(now - SessionUse.SURFACE_IDLE_MS);
            UnseenScreenAudio.step(session, SCREEN.south(distance), world(new Screen(ID, List.of())));
            session.use().expired(now + 1);
            return session.use().expired(now + 2 + SessionUse.GRACE_MS);
        }
    }

    @Test
    void aFarScreenIsHeardAtItsSpeakerAndFollowsTheLinkWhileUnseen() {
        try (UiEventFixture fixture = new UiEventFixture(ID)) {
            fixture.load("<p>screen</p>");
            SessionContext session = ClientWebManager.getSession(ID);
            BlockPos speaker = SCREEN.south(26), listener = speaker.east(3);
            session.audioPlace(new AudioPlace(true, false, SCREEN));
            session.takeUnseenAudio();
            assertFalse(UnseenScreenAudio.step(session, listener, world(new Screen(ID, List.of()))), "結んでいなければ画面から 26 ブロック");
            assertTrue(UnseenScreenAudio.step(session, listener, world(new Screen(ID, List.of(speaker)))), "見ていない間に結んだスピーカーのそば");
            assertFalse(UnseenScreenAudio.step(session, SCREEN.south(2), world(new Screen(ID, List.of(speaker)))), "結んだら画面のそばでは鳴らない");
        }
    }
}
