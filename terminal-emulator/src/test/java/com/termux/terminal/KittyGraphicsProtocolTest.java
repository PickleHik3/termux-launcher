package com.termux.terminal;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

public class KittyGraphicsProtocolTest extends TerminalTestCase {

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        withTerminalSized(8, 4);
    }

    public void testCanonicalSupportProbe() {
        assertEnteringStringGivesResponse("\033_Gi=31,s=1,v=1,a=q,t=d,f=24;AAAA\033\\",
            "\033_Gi=31;OK\033\\");
    }

    /** A feature query repeats the keys this terminal honours for the action {@code e} names. */
    public void testFeatureQueryRepeatsSupportedKeys() {
        // kitty's own two examples: placeholders with the cursor policy, and frame editing.
        assertEnteringStringGivesResponse("\033_Ga=q,i=31,e=T,U=1,C=1\033\\",
            "\033_Gi=31,e=T,C=1,U=1;OK\033\\");
        assertEnteringStringGivesResponse("\033_Ga=q,i=31,e=f,r=1,X=1\033\\",
            "\033_Gi=31,e=f,r=1,X=1;OK\033\\");
        // Shared memory, indexed colour and relative placement are left out of the answer.
        assertEnteringStringGivesResponse("\033_Ga=q,i=5,e=t,t=s,f=8,o=z\033\\",
            "\033_Gi=5,e=t,o=z;OK\033\\");
        assertEnteringStringGivesResponse("\033_Ga=q,i=5,e=p,P=3,Q=1,z=-2,c=4\033\\",
            "\033_Gi=5,e=p,c=4,z=-2;OK\033\\");
        assertEnteringStringGivesResponse("\033_Ga=q,i=5,e=t,t=f,f=100\033\\",
            "\033_Gi=5,e=t,t=f,f=100;OK\033\\");
        assertEnteringStringGivesResponse("\033_Ga=q,i=6,e=d,d=Z,z=3\033\\",
            "\033_Gi=6,e=d,d=Z,z=3;OK\033\\");
        assertEnteringStringGivesResponse("\033_Ga=q,i=6,e=d,d=r\033\\",
            "\033_Gi=6,e=d;OK\033\\");
        assertEnteringStringGivesResponse("\033_Ga=q,i=7,e=a,s=3,v=1\033\\",
            "\033_Gi=7,e=a,s=3,v=1;OK\033\\");
        assertEnteringStringGivesResponse("\033_Ga=q,i=8,e=c,r=1,c=2,C=1\033\\",
            "\033_Gi=8,e=c,r=1,c=2,C=1;OK\033\\");
        // An action nobody has: OK without e, which is what "not supported" looks like.
        assertEnteringStringGivesResponse("\033_Ga=q,i=9,e=Z,U=1\033\\", "\033_Gi=9;OK\033\\");
    }

    /** A malformed action is an unknown one: answered, never thrown out of the output loop. */
    public void testFeatureQueryWithMalformedActionIsAnsweredNotThrown() {
        assertEnteringStringGivesResponse("\033_Ga=q,i=1,e=TT\033\\", "\033_Gi=1;OK\033\\");
        assertEnteringStringGivesResponse("\033_Ga=q,i=2,e=T,z=x\033\\",
            "\033_G;EINVAL:invalid z value\033\\");
    }

    /**
     * A feature query changes nothing: a chunked upload around it carries on. The upload here is a
     * byte short on purpose, because that verdict is given the moment the last chunk arrives, and
     * it names the upload the query might have dropped.
     */
    public void testFeatureQueryLeavesAChunkedUploadAlone() {
        enterString("\033_Gi=4,s=1,v=1,f=24,m=1;AA\033\\");
        assertEnteringStringGivesResponse("\033_Ga=q,i=31,e=T,U=1\033\\",
            "\033_Gi=31,e=T,U=1;OK\033\\");
        assertEnteringStringGivesResponse("\033_Gm=0;AA\033\\",
            "\033_Gi=4;EINVAL:pixel data does not match s and v\033\\");
    }

    public void testQueryRejectsBadLengthFormatAndMedium() {
        assertEnteringStringGivesResponse("\033_Gi=1,s=2,v=1,a=q,t=d,f=24;AAAA\033\\",
            "\033_Gi=1;EINVAL:invalid image data\033\\");
        assertEnteringStringGivesResponse("\033_Gi=2,a=q,t=d,f=7;AAAA\033\\",
            "\033_Gi=2;ENOSYS:unsupported image format\033\\");
        assertEnteringStringGivesResponse("\033_Gi=3,a=q,t=s,f=100;AAAA\033\\",
            "\033_Gi=3;ENOSYS:unsupported transmission medium\033\\");
    }

    public void testPngQueryChecksHeaderAndDimensionsWithoutDisplaying() {
        byte[] header = new byte[24];
        byte[] signature = new byte[] {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10};
        System.arraycopy(signature, 0, header, 0, signature.length);
        header[12] = 'I'; header[13] = 'H'; header[14] = 'D'; header[15] = 'R';
        header[19] = 2;
        header[23] = 3;
        String payload = Base64.getEncoder().encodeToString(header);
        assertEnteringStringGivesResponse("\033_Gi=9,a=q,f=100;" + payload + "\033\\",
            "\033_Gi=9;OK\033\\");
        assertEquals(0, mTerminal.getScreen().getKittyImageBytes());
    }

    public void testQuietModesSuppressSelectedResponses() {
        assertEnteringStringGivesResponse("\033_Gi=1,s=1,v=1,a=q,f=24,q=1;AAAA\033\\", "");
        assertEnteringStringGivesResponse("\033_Gi=2,s=2,v=1,a=q,f=24,q=2;AAAA\033\\", "");
    }

    /**
     * q=2 means "suppress everything", not just failures. Only the error half was covered before, so
     * a q=2 success still wrote OK to the tty; with no application reading the reply that lands in
     * the shell's input line and corrupts the next prompt. timg sends a=T with q=2.
     */
    public void testQuietTwoAlsoSuppressesSuccessResponses() {
        assertEnteringStringGivesResponse("\033_Gi=1,s=1,v=1,a=q,f=24,q=2;AAAA\033\\", "");
        assertEnteringStringGivesResponse("\033_Gi=5,a=d,q=2;\033\\", "");
        // q=1 still reports errors, so the two levels stay distinguishable.
        assertEnteringStringGivesResponse("\033_Gi=6,s=2,v=1,a=q,f=24,q=1;AAAA\033\\",
            "\033_Gi=6;EINVAL:invalid image data\033\\");
    }

    /**
     * A control-only command carries no payload, so it has no ';'. Requiring one rejected the
     * canonical delete form outright and made the parser answer EINVAL to well-formed input.
     */
    public void testControlOnlyCommandsNeedNoPayloadSeparator() {
        assertEnteringStringGivesResponse("\033_Gi=31,s=1,v=1,a=q,t=d,f=24;AAAA\033\\",
            "\033_Gi=31;OK\033\\");
        assertEnteringStringGivesResponse("\033_Ga=d,d=I,i=31\033\\", "\033_Gi=31;OK\033\\");
        assertEnteringStringGivesResponse("\033_Gi=32,a=d\033\\", "\033_Gi=32;OK\033\\");
        // Malformed control data is still reported, so dropping the separator check did not turn the
        // parser permissive.
        assertEnteringStringGivesResponse("\033_Ga=T,f=nope\033\\",
            "\033_G;EINVAL:invalid f value\033\\");
    }

    public void testControlOnlyHeaderStartsAChunkedUploadLikeRealClients() {
        // chafa emits a control-only raw-RGBA header and then continuation chunks. The header must
        // be accepted silently and the chunks collected; a payload that does not match s and v is
        // answered when the final chunk arrives.
        enterString("\033_Gi=41,a=T,f=32,s=2,v=2,c=2,r=1,m=1\033\\");
        assertEquals("", mOutput.getOutputAndClear());
        enterString("\033_Gm=1;" + base64(new byte[8]) + "\033\\");
        assertEquals("", mOutput.getOutputAndClear());
        assertEnteringStringGivesResponse("\033_Gm=0;" + base64(new byte[4]) + "\033\\",
            "\033_Gi=41;EINVAL:pixel data does not match s and v\033\\");
    }

    public void testRawDisplayRequiresDimensions() {
        assertEnteringStringGivesResponse("\033_Gi=42,a=T,f=32;AAAA\033\\",
            "\033_Gi=42;EINVAL:raw pixel data requires s and v\033\\");
        assertEnteringStringGivesResponse("\033_Gi=43,a=T,f=24,s=2;AAAA\033\\",
            "\033_Gi=43;EINVAL:raw pixel data requires s and v\033\\");
    }

    public void testRawDisplayRejectsOversizeAtHeader() {
        // 4000 * 4000 * 4 bytes decoded is over the 32 MiB session limit, so the header is refused
        // before any chunk data is accepted.
        assertEnteringStringGivesResponse("\033_Gi=44,a=T,f=32,s=4000,v=4000,m=1\033\\",
            "\033_Gi=44;ENOSPC:decoded image exceeds session limit\033\\");
    }

    public void testRawDisplayRejectsUnknownCompression() {
        assertEnteringStringGivesResponse("\033_Gi=45,a=T,f=32,s=1,v=1,o=x;AAAA\033\\",
            "\033_Gi=45;ENOSYS:unsupported compression\033\\");
    }

    public void testUnsupportedDisplayFormatIsRejected() {
        assertEnteringStringGivesResponse("\033_Gi=46,a=T,f=7;AAAA\033\\",
            "\033_Gi=46;ENOSYS:unsupported image format\033\\");
    }

    public void testRawSingleChunkSizeMismatchIsSynchronous() {
        // 2x2 f=24 needs 12 bytes; 4 are sent.
        assertEnteringStringGivesResponse("\033_Gi=47,a=T,f=24,s=2,v=2;" + base64(new byte[4]) + "\033\\",
            "\033_Gi=47;EINVAL:pixel data does not match s and v\033\\");
    }

    public void testRawQueryHonorsZlibCompression() {
        byte[] pixels = new byte[4];
        assertEnteringStringGivesResponse("\033_Gi=48,s=1,v=1,a=q,t=d,f=32,o=z;"
            + base64(deflate(pixels)) + "\033\\", "\033_Gi=48;OK\033\\");
        assertEnteringStringGivesResponse("\033_Gi=49,s=2,v=2,a=q,t=d,f=32,o=z;"
            + base64(deflate(pixels)) + "\033\\", "\033_Gi=49;EINVAL:invalid image data\033\\");
    }

    public void testRawPixelsToArgbConvertsBothFormats() {
        int[] rgb = KittyGraphicsProtocol.rawPixelsToArgb(
            new byte[] {(byte) 0x11, (byte) 0x22, (byte) 0x33, (byte) 0xaa, (byte) 0xbb, (byte) 0xcc},
            2, 1, 24);
        assertEquals(0xff112233, rgb[0]);
        assertEquals(0xffaabbcc, rgb[1]);
        int[] rgba = KittyGraphicsProtocol.rawPixelsToArgb(
            new byte[] {(byte) 0x11, (byte) 0x22, (byte) 0x33, (byte) 0x80}, 1, 1, 32);
        assertEquals(0x80112233, rgba[0]);
        try {
            KittyGraphicsProtocol.rawPixelsToArgb(new byte[5], 1, 1, 32);
            fail();
        } catch (IllegalArgumentException expected) {
        }
    }

    public void testInflateEnforcesExactExpectedSize() {
        byte[] pixels = new byte[] {1, 2, 3, 4, 5, 6, 7, 8};
        assertTrue(java.util.Arrays.equals(pixels, KittyGraphicsProtocol.inflate(deflate(pixels), 8)));
        try {
            KittyGraphicsProtocol.inflate(deflate(pixels), 4);
            fail();
        } catch (IllegalArgumentException expected) {
        }
        try {
            KittyGraphicsProtocol.inflate(deflate(pixels), 16);
            fail();
        } catch (IllegalArgumentException expected) {
        }
        try {
            KittyGraphicsProtocol.inflate(new byte[] {0x00, 0x00}, 8);
            fail();
        } catch (IllegalArgumentException expected) {
        }
    }

    public void testPlacementOfUnknownImageAnswersEnoent() {
        assertEnteringStringGivesResponse("\033_Ga=p,i=99\033\\",
            "\033_Gi=99;ENOENT:image not found\033\\");
        assertEnteringStringGivesResponse("\033_Ga=p,I=44\033\\",
            "\033_GI=44;ENOENT:image not found\033\\");
    }

    public void testStoreOnlyTransmissionRequiresAnIdentifier() {
        assertEnteringStringGivesResponse("\033_Ga=t,f=24,s=1,v=1;AAAA\033\\",
            "\033_G;EINVAL:storing an image requires i or I\033\\");
    }

    public void testAnimationActionsOnMissingImagesAnswerEnoent() {
        assertEnteringStringGivesResponse("\033_Gi=3,a=a\033\\",
            "\033_Gi=3;ENOENT:image not found\033\\");
        assertEnteringStringGivesResponse("\033_Gi=3,a=f,f=24,s=1,v=1;AAAA\033\\",
            "\033_Gi=3;ENOENT:image not found\033\\");
        assertEnteringStringGivesResponse("\033_Gi=3,a=c\033\\",
            "\033_Gi=3;ENOENT:image not found\033\\");
    }

    public void testAnimationControlSucceedsSilentlyOnAReservedImage() {
        // The reservation is synchronous, so the entry exists while its decode is still pending.
        enterString("\033_Gi=44,a=t,f=24,s=1,v=1;AAAA\033\\");
        // Matching kitty, a successful a=a produces no reply at all.
        assertEnteringStringGivesResponse("\033_Gi=44,a=a,s=3,v=2,r=1,z=120\033\\", "");
    }

    public void testFrameTransmitValidatesItsRectangleSynchronously() {
        enterString("\033_Gi=45,a=t,f=24,s=2,v=2;" + base64(new byte[12]) + "\033\\");
        assertEnteringStringGivesResponse("\033_Gi=45,a=f,f=24,s=3,v=1,x=0,y=0;" + base64(new byte[9]) + "\033\\",
            "\033_Gi=45;EINVAL:frame rectangle out of bounds\033\\");
        assertEnteringStringGivesResponse("\033_Gi=45,a=f,f=24,s=1,v=1,x=2,y=0;AAAA\033\\",
            "\033_Gi=45;EINVAL:frame rectangle out of bounds\033\\");
    }

    public void testFrameChunksMustRepeatTheFrameAction() {
        enterString("\033_Gi=46,a=t,f=24,s=1,v=1;AAAA\033\\");
        enterString("\033_Gi=46,a=f,f=24,s=1,v=1,m=1;AA\033\\");
        // A continuation chunk may carry a=f alongside m and q, so it must not read as a new command.
        assertEnteringStringGivesResponse("\033_Ga=f,m=1,q=1;AA\033\\", "");
        // A fresh non-continuation command interrupts the pending frame upload.
        assertEnteringStringGivesResponse("\033_Gi=47,a=t,f=24,s=1,v=1;AAAA\033\\",
            "\033_Gi=46;EINVAL:chunk upload interrupted\033\\");
    }

    public void testComposeValidatesFramesAndRectanglesSynchronously() {
        enterString("\033_Gi=48,a=t,f=24,s=4,v=4;" + base64(new byte[48]) + "\033\\");
        assertEnteringStringGivesResponse("\033_Gi=48,a=c,r=2,c=1\033\\",
            "\033_Gi=48;ENOENT:no such frame\033\\");
        assertEnteringStringGivesResponse("\033_Gi=48,a=c,r=1,c=1,w=9,h=1\033\\",
            "\033_Gi=48;EINVAL:rectangle out of bounds\033\\");
        assertEnteringStringGivesResponse("\033_Gi=48,a=c,r=1,c=1,w=2,h=2,x=1,y=1,X=0,Y=0\033\\",
            "\033_Gi=48;EINVAL:source and destination rectangles overlap\033\\");
    }

    /**
     * A GIF arrives as one burst of a=f, and each frame's decode lands back on the update thread
     * long after the whole burst has been accepted. The accept-time gate must therefore count the
     * frame it just let through; counting only what has already committed lets the entire burst
     * pass against a ledger that stays empty until the last of it lands.
     */
    public void testFrameBurstIsCountedWhileItsDecodesAreStillInFlight() {
        // o=z skips the synchronous payload-length check, so s and v alone fix the reservation and
        // the never-drained decodes stand in for slow ones.
        enterString("\033_Gi=60,a=t,f=24,o=z,s=4,v=4;AAAA\033\\");
        mOutput.getOutputAndClear();
        String frame = "\033_Gi=60,a=f,f=24,o=z,s=4,v=4,z=40;AAAA\033\\";
        for (int i = 0; i < KittyImageStore.MAX_FRAMES_PER_IMAGE; i++) {
            enterString(frame);
            assertEquals("frame " + i + " is within the per-image limit", "",
                mOutput.getOutputAndClear());
        }
        // Every frame of the limit is spoken for by one that is still decoding.
        assertEnteringStringGivesResponse(frame, "\033_Gi=60;ENOSPC:frame store is full\033\\");
    }

    /**
     * Closing a pane used to leave everything behind: the pending animation tick sits on the main
     * looper holding the emulator, both buffers and every stored frame, and re-arms itself each
     * time it runs, so nothing ever breaks the chain.
     */
    public void testShutdownReleasesTheStoreSoAClosedPaneKeepsNothing() {
        enterString("\033_Gi=61,a=t,f=24,s=1,v=1;AAAA\033\\");
        mOutput.getOutputAndClear();
        // While the session lives the reservation answers, decode still pending or not.
        assertEnteringStringGivesResponse("\033_Gi=61,a=a\033\\", "");
        mTerminal.shutdownKittyGraphics();
        assertEnteringStringGivesResponse("\033_Gi=61,a=a\033\\",
            "\033_Gi=61;ENOENT:image not found\033\\");
    }

    /**
     * A full-screen program — herdr, tmux, vim, less — enters the alternate screen when it starts
     * and leaves it when it exits. Neither is a reason to destroy the images the main screen is
     * displaying: the two buffers own their own cells, so nothing needs throwing away to keep them
     * apart, and the alternate buffer is blanked on entry anyway. Running one used to take the
     * fastfetch banner with it and leave a hole where the logo had been.
     */
    public void testStoredImagesSurviveAnAlternateScreenRoundTrip() {
        enterString("\033_Gi=70,a=t,f=24,s=1,v=1;AAAA\033\\");
        mOutput.getOutputAndClear();
        enterString("\033[?1049h");
        enterString("\033[?1049l");
        assertEnteringStringGivesResponse("\033_Gi=70,a=a\033\\", "");
    }

    /** A full terminal reset is still a reset: RIS means start again from nothing. */
    public void testAFullResetStillClearsTheStore() {
        enterString("\033_Gi=71,a=t,f=24,s=1,v=1;AAAA\033\\");
        mOutput.getOutputAndClear();
        enterString("\033c");
        assertEnteringStringGivesResponse("\033_Gi=71,a=a\033\\",
            "\033_Gi=71;ENOENT:image not found\033\\");
    }

    public void testDeleteFrameFormsOnAFramelessImage() {
        enterString("\033_Gi=49,a=t,f=24,s=1,v=1;AAAA\033\\");
        // d=f with no extra frames is a no-op; d=F deletes the whole image.
        assertEnteringStringGivesResponse("\033_Gi=49,a=d,d=f\033\\", "\033_Gi=49;OK\033\\");
        assertEnteringStringGivesResponse("\033_Gi=49,a=d,d=F\033\\", "\033_Gi=49;OK\033\\");
        assertEnteringStringGivesResponse("\033_Gi=49,a=a\033\\",
            "\033_Gi=49;ENOENT:image not found\033\\");
    }

    public void testComposeRegionBlendsAndReplaces() {
        int[] under = { 0xff000000, 0xff000000, 0xff000000, 0xff000000 };
        int[] over = { 0x80ff0000, 0x00ff0000, 0xffffffff, 0x40008000 };
        int[] blended = under.clone();
        KittyGraphicsProtocol.composeRegion(blended, 2, over, 2, 2, 2, 0, 0, 0, 0, false);
        assertEquals("opaque over pixel replaces", 0xffffffff, blended[2]);
        assertEquals("fully transparent over pixel leaves the canvas", 0xff000000, blended[1]);
        assertEquals("alpha stays full over an opaque canvas", 0xff, blended[0] >>> 24);
        assertEquals("half red over black is half-bright red", 0x80, (blended[0] >> 16) & 0xff);
        int[] replaced = under.clone();
        KittyGraphicsProtocol.composeRegion(replaced, 2, over, 2, 2, 2, 0, 0, 0, 0, true);
        assertEquals("replace mode copies alpha verbatim", 0x00ff0000, replaced[1]);
        int[] offset = new int[9];
        KittyGraphicsProtocol.composeRegion(offset, 3, over, 2, 1, 1, 1, 1, 2, 2, true);
        assertEquals("offsets address the right cells", 0x40008000, offset[8]);
        assertEquals(0, offset[0]);
    }

    public void testUnchunkedTransmissionFarBeyondTheOldApcCeilingIsAcceptedWhole() {
        // kitten icat sends a whole image as ONE unchunked APC (43 KB observed on device); the old
        // 16 KiB generic APC ceiling cut it off mid-payload and printed the tail as a base64 wall.
        // 24000 raw bytes encode to 32000 characters, well past that ceiling.
        enterString("\033_Gi=61,a=t,q=2,f=24,s=100,v=80;" + base64(new byte[24000]) + "\033\\");
        assertEquals("", mOutput.getOutputAndClear());
        assertEquals(0, mTerminal.getCursorRow());
        assertEquals(0, mTerminal.getCursorCol());
        // The image really arrived: a virtual placement of it succeeds.
        assertEnteringStringGivesResponse("\033_Gi=61,p=5,a=p,U=1,c=2,r=2\033\\",
            "\033_Gi=61,p=5;OK\033\\");
    }

    public void testMidPayloadFailureAbsorbsTheRemainderInsteadOfPrintingIt() {
        enterString("\033_Gi=62,a=T,f=24,s=2,v=2;abc!" + base64(new byte[500]) + "\033\\");
        assertEquals("\033_Gi=62;EINVAL:invalid base64 payload\033\\", mOutput.getOutputAndClear());
        assertEquals(0, mTerminal.getCursorRow());
        assertEquals(0, mTerminal.getCursorCol());
        enterString("Z");
        assertEquals(1, mTerminal.getCursorCol());
    }

    public void testOversizedForeignApcIsAbsorbedNotLeaked() {
        StringBuilder big = new StringBuilder("\033_X");
        for (int i = 0; i < TerminalEmulator.MAX_STRING_SEQUENCE_LENGTH + 100; i++) big.append('y');
        big.append("\033\\");
        enterString(big.toString());
        assertEquals("", mOutput.getOutputAndClear());
        assertEquals(0, mTerminal.getCursorRow());
        assertEquals(0, mTerminal.getCursorCol());
        enterString("Z");
        assertEquals(1, mTerminal.getCursorCol());
    }

    public void testCancelMidStreamLeavesTheProtocolCleanForTheNextImage() {
        enterString("\033_Gi=63,a=t,q=2,f=24,s=2,v=2;AAAA");
        enterString("\u0018"); // CAN cancels the sequence (and echoes the usual replacement glyph).
        mOutput.getOutputAndClear();
        enterString("\033_Gi=64,a=t,q=2,f=24,s=2,v=2;" + base64(new byte[12]) + "\033\\");
        assertEquals("no 'chunk upload interrupted' noise after a cancelled stream",
            "", mOutput.getOutputAndClear());
        assertEnteringStringGivesResponse("\033_Gi=64,p=3,a=p,U=1,c=1,r=1\033\\",
            "\033_Gi=64,p=3;OK\033\\");
    }

    public void testUnicodePlaceholderVirtualPlacementsAreStoredAndDeletedById() {
        enterString("\033_Gi=3,a=t,q=2,f=24,s=2,v=2;" + base64(new byte[12]) + "\033\\");
        assertEnteringStringGivesResponse("\033_Gi=3,p=7,a=p,U=1,c=2,r=2\033\\",
            "\033_Gi=3,p=7;OK\033\\");
        assertTrue(mTerminal.hasKittyVirtualPlacement(3, 7));

        assertEnteringStringGivesResponse("\033_Gi=3,p=7,a=d,d=i\033\\",
            "\033_Gi=3,p=7;OK\033\\");
        assertFalse(mTerminal.hasKittyVirtualPlacement(3, 7));
        // Lowercase deletion removed the prototype, not the stored image.
        assertEnteringStringGivesResponse("\033_Gi=3,p=8,a=p,U=1,c=2,r=2\033\\",
            "\033_Gi=3,p=8;OK\033\\");
        // Location-based deletion never touches invisible virtual placements, even in free mode.
        assertEnteringStringGivesResponse("\033_Ga=d,d=A\033\\", "");
        assertTrue(mTerminal.hasKittyVirtualPlacement(3, 8));
        assertEnteringStringGivesResponse("\033_Gi=3,p=8,a=d,d=I\033\\",
            "\033_Gi=3,p=8;OK\033\\");
        assertFalse(mTerminal.hasKittyVirtualPlacement(3, 8));
        assertEnteringStringGivesResponse("\033_Gi=3,a=p\033\\",
            "\033_Gi=3;ENOENT:image not found\033\\");
    }

    /**
     * The renderer replays a row showing an image unless that image's stamp moved, so the stamp
     * has to be readable through the protocol and has to be 0 for an image that is not there: a
     * placeholder cell whose image has not arrived draws nothing, and has to be drawn on the frame
     * it does.
     */
    public void testImageGenerationIsReadableThroughTheProtocolAndZeroWhenTheImageIsGone() {
        assertEquals("nothing was ever transmitted under this id", 0,
            mTerminal.getKittyImageGeneration(3));

        enterString("\033_Gi=3,a=t,q=2,f=24,s=2,v=2;" + base64(new byte[12]) + "\033\\");
        long transmitted = mTerminal.getKittyImageGeneration(3);
        assertTrue(transmitted > 0);

        enterString("\033_Gi=3,p=7,a=p,U=1,c=2,r=2,q=2\033\\");
        long placed = mTerminal.getKittyImageGeneration(3);
        assertTrue("a virtual placement is half of what a placeholder cell draws",
            placed > transmitted);

        enterString("\033_Gi=3,p=7,a=d,d=i,q=2\033\\");
        assertTrue("and taking it away is the other half",
            mTerminal.getKittyImageGeneration(3) > placed);

        enterString("\033_Gi=3,a=d,d=I,q=2\033\\");
        assertEquals("a freed image draws nothing at all", 0,
            mTerminal.getKittyImageGeneration(3));
    }

    /**
     * The coarse on-screen test for an image displayed through Unicode placeholders, which is what
     * decides whether an animation's frame flip is worth a redraw. Scoped to the rows in view: an
     * animation scrolled into the transcript keeps its place in its frames and stops costing them.
     */
    public void testPlaceholderCellsAreFoundOnlyInTheRowsInView() {
        TerminalBuffer screen = mTerminal.getScreen();
        assertFalse(screen.hasKittyPlaceholderCellInRows(0, 4));

        enterString(new String(Character.toChars(KittyUnicodePlaceholder.CODE_POINT)) + "\r\n");
        assertTrue(screen.hasKittyPlaceholderCellInRows(0, 4));

        // Push the placeholder row off the top of the four-row screen.
        enterString("a\r\nb\r\nc\r\nd\r\n");
        assertFalse("out of view, so no frame of it is worth a redraw",
            screen.hasKittyPlaceholderCellInRows(0, 4));
        assertTrue("and found again when the transcript is scrolled back to it",
            screen.hasKittyPlaceholderCellInRows(-4, 4));
    }

    public void testTransmitAndDisplayCanCreateVirtualPlacementWithoutStampingCells() {
        enterString("\033_Gi=4,p=9,a=T,U=1,q=2,f=24,s=2,v=2,c=2,r=2;"
            + base64(new byte[12]) + "\033\\");
        assertTrue(mTerminal.hasKittyVirtualPlacement(4, 9));
        assertEquals("virtual placement must not write bitmap cells", 0,
            mTerminal.getScreen().getKittyImageBytes());
        assertEnteringStringGivesResponse("\033_Gi=4,a=p,U=2\033\\",
            "\033_Gi=4;EINVAL:unsupported unicode placeholder mode\033\\");
    }

    public void testDeleteFormsValidateTheirRequiredKeys() {
        assertEnteringStringGivesResponse("\033_Ga=d,d=p\033\\",
            "\033_G;EINVAL:delete by position requires x and y\033\\");
        assertEnteringStringGivesResponse("\033_Ga=d,d=q,x=1,y=1\033\\",
            "\033_G;EINVAL:delete by position requires x and y\033\\");
        assertEnteringStringGivesResponse("\033_Ga=d,d=x\033\\",
            "\033_G;EINVAL:delete by column requires x\033\\");
        assertEnteringStringGivesResponse("\033_Ga=d,d=y\033\\",
            "\033_G;EINVAL:delete by row requires y\033\\");
        assertEnteringStringGivesResponse("\033_Ga=d,d=z\033\\",
            "\033_G;EINVAL:delete by z requires z\033\\");
        assertEnteringStringGivesResponse("\033_Ga=d,d=n\033\\",
            "\033_G;EINVAL:delete by number requires I\033\\");
        assertEnteringStringGivesResponse("\033_Ga=d,d=w\033\\",
            "\033_G;EINVAL:unknown delete specifier\033\\");
    }

    public void testDeleteFormsWithValidKeysAnswerOkOnEmptyScreen() {
        // Idempotent deletes: nothing on screen still answers OK, and only identified commands reply.
        assertEnteringStringGivesResponse("\033_Ga=d,d=a\033\\", "");
        assertEnteringStringGivesResponse("\033_Gi=8,a=d,d=I\033\\", "\033_Gi=8;OK\033\\");
        assertEnteringStringGivesResponse("\033_Gi=8,a=d,d=p,x=1,y=1\033\\", "\033_Gi=8;OK\033\\");
        assertEnteringStringGivesResponse("\033_Gi=8,a=d,d=q,x=1,y=1,z=0\033\\", "\033_Gi=8;OK\033\\");
        assertEnteringStringGivesResponse("\033_Gi=8,a=d,d=c\033\\", "\033_Gi=8;OK\033\\");
        assertEnteringStringGivesResponse("\033_Gi=8,a=d,d=Z,z=-1\033\\", "\033_Gi=8;OK\033\\");
    }

    public void testComputeCropClampsAndRejects() {
        assertTrue(java.util.Arrays.equals(new int[] {0, 0, 10, 8},
            KittyGraphicsProtocol.computeCrop(10, 8, 0, 0, 0, 0)));
        assertTrue(java.util.Arrays.equals(new int[] {2, 3, 4, 5},
            KittyGraphicsProtocol.computeCrop(10, 8, 2, 3, 4, 5)));
        assertTrue("width and height clamp to the image edge", java.util.Arrays.equals(new int[] {8, 6, 2, 2},
            KittyGraphicsProtocol.computeCrop(10, 8, 8, 6, 99, 99)));
        assertNull(KittyGraphicsProtocol.computeCrop(10, 8, 10, 0, 1, 1));
        assertNull(KittyGraphicsProtocol.computeCrop(10, 8, 0, 8, 1, 1));
        assertNull(KittyGraphicsProtocol.computeCrop(10, 8, -1, 0, 1, 1));
        assertNull(KittyGraphicsProtocol.computeCrop(10, 8, 0, 0, -1, 0));
    }

    public void testPlacementSourceRectangleIsValidatedAgainstReservedDimensions() {
        // A raw store transmission reserves its dimensions synchronously, so a following placement
        // with an out-of-range source rectangle is rejected synchronously too — even though the
        // pixel decode itself is still in flight on the worker.
        enterString("\033_Gi=21,a=t,q=2,f=24,s=2,v=2;" + base64(new byte[12]) + "\033\\");
        assertEnteringStringGivesResponse("\033_Gi=21,a=p,q=1,x=5\033\\",
            "\033_Gi=21;EINVAL:invalid source rectangle\033\\");
    }

    /**
     * t=f: the payload is the base64 of a path and the pixels come from that file. Programs that
     * render images from a plugin — md-render.nvim among them — never transmit inline, so a
     * direct-only implementation shows them nothing at all.
     */
    public void testFileMediumReadsThePngNamedByItsPayloadAndKeepsTheFile() throws IOException {
        File png = tempFile("tty-graphics-protocol-", ".png", pngHeader(2, 3));
        enterString("\033_Gi=80,a=t,f=100,t=f;" + base64Path(png) + "\033\\");
        assertEquals("a readable PNG is accepted silently", "", mOutput.getOutputAndClear());
        // The reservation is synchronous, so the image resolves before its decode lands.
        assertEnteringStringGivesResponse("\033_Gi=80,p=5,a=p,U=1,c=2,r=2\033\\",
            "\033_Gi=80,p=5;OK\033\\");
        assertTrue("t=f must never delete the client's file", png.exists());
    }

    /** t=t hands the file over: it is read once and deleted, as kitty does. */
    public void testTemporaryFileMediumDeletesTheFileAfterReadingIt() throws IOException {
        File png = tempFile("tty-graphics-protocol-", ".png", pngHeader(2, 2));
        enterString("\033_Gi=81,a=t,f=100,t=t;" + base64Path(png) + "\033\\");
        assertEquals("", mOutput.getOutputAndClear());
        assertEnteringStringGivesResponse("\033_Gi=81,p=6,a=p,U=1,c=2,r=2\033\\",
            "\033_Gi=81,p=6;OK\033\\");
        assertFalse("a temporary file is consumed", png.exists());
    }

    /** Its data is deleted on another thread: that can take most of a second on busy storage. */
    public void testATemporaryFilesDataIsNotDeletedOnTheTerminalThread() throws IOException {
        File png = tempFile("tty-graphics-protocol-", ".png", pngHeader(2, 2));
        java.util.List<Runnable> work = new java.util.ArrayList<>();
        java.util.concurrent.Executor own = KittyTempFiles.deleter;
        KittyTempFiles.deleter = work::add;
        try {
            enterString("\033_Gi=83,a=t,f=100,t=t;" + base64Path(png) + "\033\\");
            assertFalse(png.exists());
            assertEquals(1, work.size());
        } finally {
            KittyTempFiles.deleter = own;
            for (Runnable delete : work) delete.run();
        }
    }

    /**
     * Deleting what a client names is only safe under kitty's rule: the path must carry the
     * protocol marker and live in a temporary directory. The rule is on the deletion, not on the
     * read — a plugin that converts an image writes it to vim's own tempname, which carries no
     * marker — so such a file is rendered and then left exactly where the client put it.
     */
    public void testTemporaryFileMediumKeepsAFileItMayNotDelete() throws IOException {
        File outside = tempFile("nvim-converted-", ".png", pngHeader(2, 2));
        enterString("\033_Gi=82,a=t,f=100,t=t;" + base64Path(outside) + "\033\\");
        assertEquals("the image is still read", "", mOutput.getOutputAndClear());
        assertEnteringStringGivesResponse("\033_Gi=82,p=9,a=p,U=1,c=2,r=2\033\\",
            "\033_Gi=82,p=9;OK\033\\");
        assertTrue("a path outside the deletable set is left alone", outside.exists());
    }

    public void testFileMediumAnswersEbadfForAFileItCannotRead() throws IOException {
        File missing = tempFile("tty-graphics-protocol-", ".png", pngHeader(1, 1));
        assertTrue(missing.delete());
        assertEnteringStringGivesResponse("\033_Gi=85,a=t,f=100,t=f;" + base64Path(missing) + "\033\\",
            "\033_Gi=85;EBADF:cannot read transmission file\033\\");
        assertEnteringStringGivesResponse("\033_Gi=86,a=t,f=100,t=f;\033\\",
            "\033_Gi=86;EINVAL:file transmission requires a path\033\\");
    }

    /** O= and S= window the file: only those bytes are the image. */
    public void testFileMediumHonoursOffsetAndSize() throws IOException {
        byte[] padded = new byte[] {9, 9, 9, 9, 9, 0x11, 0x22, 0x33, 7, 7};
        File raw = tempFile("tty-graphics-protocol-", ".rgb", padded);
        enterString("\033_Gi=87,a=t,f=24,s=1,v=1,t=f,O=5,S=3;" + base64Path(raw) + "\033\\");
        assertEquals("the window is exactly one RGB pixel", "", mOutput.getOutputAndClear());
        assertEnteringStringGivesResponse("\033_Gi=87,p=7,a=p,U=1,c=1,r=1\033\\",
            "\033_Gi=87,p=7;OK\033\\");
        // A window that does not match s and v is reported exactly as a direct payload would be.
        assertEnteringStringGivesResponse("\033_Gi=88,a=t,f=24,s=1,v=1,t=f,O=5,S=2;"
                + base64Path(raw) + "\033\\",
            "\033_Gi=88;EINVAL:pixel data does not match s and v\033\\");
        assertEnteringStringGivesResponse("\033_Gi=89,a=t,f=24,s=1,v=1,t=f,O=99;"
                + base64Path(raw) + "\033\\",
            "\033_Gi=89;EINVAL:file transmission window is empty\033\\");
    }

    /** The support probe may name a file too, and a probed temporary file is still consumed. */
    public void testQueryAcceptsTheFileMediums() throws IOException {
        File png = tempFile("tty-graphics-protocol-", ".png", pngHeader(2, 3));
        assertEnteringStringGivesResponse("\033_Gi=90,a=q,f=100,t=f;" + base64Path(png) + "\033\\",
            "\033_Gi=90;OK\033\\");
        assertTrue(png.exists());
        assertEnteringStringGivesResponse("\033_Gi=91,a=q,f=100,t=t;" + base64Path(png) + "\033\\",
            "\033_Gi=91;OK\033\\");
        assertFalse(png.exists());
    }

    /** Shared memory stays out: there is no POSIX shm segment to map in an Android app. */
    public void testSharedMemoryMediumRemainsUnsupported() {
        assertEnteringStringGivesResponse("\033_Gi=92,a=T,f=100,t=s;AAAA\033\\",
            "\033_Gi=92;ENOSYS:unsupported transmission medium\033\\");
        assertEnteringStringGivesResponse("\033_Gi=93,a=q,f=100,t=s;AAAA\033\\",
            "\033_Gi=93;ENOSYS:unsupported transmission medium\033\\");
    }

    private static File tempFile(String prefix, String suffix, byte[] contents) throws IOException {
        File file = File.createTempFile(prefix, suffix);
        file.deleteOnExit();
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(contents);
        }
        return file;
    }

    private static String base64Path(File file) throws IOException {
        return base64(file.getCanonicalPath().getBytes(StandardCharsets.UTF_8));
    }

    /** The 24 header bytes {@code pngDimensions} reads; enough to reserve and to fail a decode. */
    private static byte[] pngHeader(int width, int height) {
        byte[] header = new byte[24];
        byte[] signature = new byte[] {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10};
        System.arraycopy(signature, 0, header, 0, signature.length);
        header[12] = 'I'; header[13] = 'H'; header[14] = 'D'; header[15] = 'R';
        header[19] = (byte) width;
        header[23] = (byte) height;
        return header;
    }

    private static String base64(byte[] data) {
        return Base64.getEncoder().encodeToString(data);
    }

    private static byte[] deflate(byte[] data) {
        java.util.zip.Deflater deflater = new java.util.zip.Deflater();
        deflater.setInput(data);
        deflater.finish();
        byte[] buffer = new byte[256];
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        while (!deflater.finished()) {
            int produced = deflater.deflate(buffer);
            out.write(buffer, 0, produced);
        }
        deflater.end();
        return out.toByteArray();
    }

    public void testChunkedUploadCollectsDataAndReportsInvalidPngAtEnd() {
        enterString("\033_Gi=7,a=T,f=100,m=1;bm90\033\\");
        assertEquals("", mOutput.getOutputAndClear());
        assertEnteringStringGivesResponse("\033_Gm=0;cG5n\033\\",
            "\033_Gi=7;EINVAL:invalid PNG\033\\");
    }

    public void testDeleteAbortsChunkedUpload() {
        enterString("\033_Gi=7,a=T,f=100,m=1;bm90\033\\");
        assertEnteringStringGivesResponse("\033_Ga=d,d=I,i=7;\033\\", "\033_Gi=7;OK\033\\");
        // The old upload is gone, so a continuation is rejected as an unsupported standalone transmit.
        assertEnteringStringGivesResponse("\033_Gm=0;cG5n\033\\", "");
    }

    public void testNonGraphicsApcRemainsIgnored() {
        assertEnteringStringGivesResponse("\033_not graphics\033\\", "");
        assertFalse(mTerminal.getScreen().getTranscriptText().contains("graphics"));
    }

    public void testCommandParserRejectsUnboundedOrInvalidControls() {
        try {
            KittyGraphicsProtocol.Command.parse("i=-1");
            fail();
        } catch (IllegalArgumentException expected) {
        }
        try {
            KittyGraphicsProtocol.Command.parse("format=100");
            fail();
        } catch (IllegalArgumentException expected) {
        }
    }
}
