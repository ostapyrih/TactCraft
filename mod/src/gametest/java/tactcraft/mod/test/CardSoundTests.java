package tactcraft.mod.test;

import io.netty.buffer.Unpooled;
import java.util.Arrays;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import tactcraft.emulator.CardSound;
import tactcraft.emulator.IoPort;
import tactcraft.mod.Registry;
import tactcraft.mod.TactCraft;
import tactcraft.mod.block.CaseBack;
import tactcraft.mod.block.PcCaseBlockEntity;
import tactcraft.mod.client.CardMixer;
import tactcraft.mod.computer.HardwareCheck;
import tactcraft.mod.network.CardSoundPayload;
import tactcraft.mod.sound.CardSoundSender;
import tactcraft.mod.sound.SpeakersBlock;
import tactcraft.mod.sound.SpeakersBlockEntity;
import tactcraft.mod.tv.TvBlockEntity;

@GameTestHolder(TactCraft.ID)
@PrefixGameTestTemplate(false)
public final class CardSoundTests {
    private static final BlockPos SPEAKERS = new BlockPos(1, 1, 1);

    private static SpeakersBlockEntity speakers(GameTestHelper test) {
        test.setBlock(SPEAKERS, Registry.SPEAKERS.get());
        return (SpeakersBlockEntity) test.getLevel().getBlockEntity(test.absolutePos(SPEAKERS));
    }

    private static void turn(ServerPlayer player, SpeakersBlockEntity speakers) {
        ComputerTests.click(player, speakers.getBlockPos(), Direction.NORTH, SpeakersBlock.KNOB.getCenter().x, SpeakersBlock.KNOB.getCenter().y);
    }

    @GameTest(template = "empty")
    public static void speakersTakeTheSoundOfACard(GameTestHelper test) {
        PcCaseBlockEntity computer = TestComputer.build(test.getLevel(), test.absolutePos(ComputerTests.POS), Direction.NORTH, true);
        SpeakersBlockEntity speakers = speakers(test);
        test.setBlock(SPEAKERS.above(2), Registry.TV_COLOR.get());
        TvBlockEntity tv = (TvBlockEntity) test.getLevel().getBlockEntity(test.absolutePos(SPEAKERS.above(2)));
        BlockPos pc = computer.getBlockPos(), pos = speakers.getBlockPos();
        ServerPlayer player = ComputerTests.enter(test);
        test.runAfterDelay(8, () -> {
            player.setItemInHand(InteractionHand.MAIN_HAND, Registry.AUDIO_CABLE.toStack());
            ComputerTests.click(player, pos, Direction.WEST, 0.3);
            ComputerTests.clickPort(player, pc, 0);
            test.assertTrue(computer.soundOutput() == null, "that is the video card");
            computer.parts().setStackInSlot(10, Registry.CARD_SOUND.toStack());
            test.assertTrue(computer.card(3) == CaseBack.Card.SOUND && HardwareCheck.ports(computer.parts()).contains(IoPort.SOUND_IRQ7), "no card");
            ComputerTests.click(player, tv.getBlockPos(), Direction.WEST, 0.3);
            ComputerTests.clickPort(player, pc, 3);
            test.assertTrue(tv.soundSource() == null, "a television has no 3.5 mm socket");
            ComputerTests.click(player, pos, Direction.WEST, 0.3);
            ComputerTests.clickPort(player, pc, 3);
            test.assertTrue(pc.equals(speakers.soundSource()) && pos.equals(computer.soundOutput()) && player.getMainHandItem().isEmpty(), "should be connected");
            var tag = speakers.saveWithoutMetadata(test.getLevel().registryAccess());
            speakers.loadWithComponents(tag, test.getLevel().registryAccess());
            test.assertTrue(pc.equals(speakers.soundSource()), "forgotten");
            player.setItemInHand(InteractionHand.MAIN_HAND, Registry.SCREWDRIVER.toStack());
            ComputerTests.clickPort(player, pc, 3);
            test.assertTrue(computer.soundOutput() == null && player.getInventory().contains(Registry.AUDIO_CABLE.toStack()), "should be off again");
            player.setItemInHand(InteractionHand.MAIN_HAND, Registry.AUDIO_RCA_CABLE.toStack());
            ComputerTests.clickPort(player, pc, 3);
            ComputerTests.click(player, tv.getBlockPos(), Direction.WEST, 0.3);
            test.assertTrue(pc.equals(tv.soundSource()) && tv.getBlockPos().equals(computer.soundOutput()), "a television, in the other order");
            ComputerTests.leave(test, player);
            computer.parts().setStackInSlot(10, net.minecraft.world.item.ItemStack.EMPTY);
        });
        test.runAfterDelay(20, () -> {
            test.assertTrue(tv.soundSource() == null, "no card, no cable");
            test.assertItemEntityPresent(Registry.AUDIO_RCA_CABLE.get(), SPEAKERS.above(2), 3);
            test.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void speakersNeedPower(GameTestHelper test) {
        SpeakersBlockEntity speakers = speakers(test);
        ServerPlayer player = ComputerTests.enter(test);
        turn(player, speakers);
        test.assertTrue(speakers.volume() == 1 && (speakers.loudness() > 0) != TestPower.exists(), "with VoltCraft they need an outlet");
        TestPower.connect(test.getLevel(), speakers.getBlockPos(), Direction.NORTH, speakers.getBlockPos());
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(speakers.isLit(), "no power"))
                .thenExecute(() -> {
                    for (int i = 1; i < SpeakersBlockEntity.LOUDEST; i++) {
                        turn(player, speakers);
                    }
                    test.assertTrue(speakers.loudness() == 1, "the loudest");
                    turn(player, speakers);
                    test.assertFalse(speakers.isLit(), "off again");
                    ComputerTests.leave(test, player);
                })
                .thenSucceed();
    }

    /** Whoever fits the card sets its jumper so that nothing else is disturbed. */
    @GameTest(template = "empty")
    public static void soundCardFindsAFreeInterrupt(GameTestHelper test) {
        PcCaseBlockEntity computer = TestComputer.build(test.getLevel(), test.absolutePos(ComputerTests.POS), Direction.NORTH, true);
        computer.parts().setStackInSlot(10, Registry.CARD_PARALLEL.toStack());
        computer.parts().setStackInSlot(11, Registry.CARD_SOUND.toStack());
        test.assertTrue(HardwareCheck.ports(computer.parts()).contains(IoPort.SOUND_IRQ5), "the printer port has interrupt 7");
        computer.parts().setStackInSlot(8, Registry.CARD_NE1000.toStack());
        test.assertTrue(HardwareCheck.ports(computer.parts()).contains(IoPort.SOUND_IRQ3), "and the network has 5");
        test.succeed();
    }

    /** From the floppy to the ears: PLAY runs, and the speakers get its notes until it is switched off. */
    @GameTest(template = "empty", timeoutTicks = 12_000)
    public static void playerIsHeard(GameTestHelper test) {
        ServerPlayer player = ComputerTests.enter(test);
        PcCaseBlockEntity computer = PhoneTests.computer(player, test.absolutePos(ComputerTests.POS), Registry.FLOPPY_SOUND);
        computer.parts().setStackInSlot(10, Registry.CARD_SOUND.toStack());
        test.startSequence()
                .thenIdle(10)
                .thenExecute(() -> computer.togglePower(player))
                .thenWaitUntil(() -> ComputerTests.see(test, computer, "Press any key"))
                .thenExecute(() -> ComputerTests.type(computer, 0x01, 0x81))
                .thenWaitUntil(() -> ComputerTests.see(test, computer, "A:\\>"))
                .thenExecute(() -> ComputerTests.type(computer, "b:\r"))
                .thenWaitUntil(() -> ComputerTests.see(test, computer, "B:\\>"))
                .thenExecute(() -> ComputerTests.type(computer, "play\r"))
                .thenWaitUntil(() -> ComputerTests.see(test, computer, "ODEJOY"))
                .thenExecute(() -> ComputerTests.type(computer, 0x50, 0xD0, 0x1C, 0x9C))  // the second is a tune
                .thenWaitUntil(() -> test.assertTrue(computer.synthRegisters() != null && computer.synthRegisters()[0xB0] != 0, "no note yet"))
                .thenExecute(() -> {
                    computer.togglePower(player);
                    test.assertTrue(computer.synthRegisters() == null, "off");
                    ComputerTests.leave(test, player);
                })
                .thenSucceed();
    }

    /** What travels to the players makes the sound again. */
    @GameTest(template = "empty")
    public static void soundSurvivesTheNetwork(GameTestHelper test) {
        byte[] wave = new byte[600];
        for (int i = 0; i < wave.length; i++) {
            wave[i] = (byte) (128 + 60 * Math.sin(i / 5.0));
        }
        int[] note = {CardSound.write(0, 0x20, 1), CardSound.write(0, 0x23, 1), CardSound.write(0, 0x40, 0x10), CardSound.write(0, 0x60, 0xF0),
                CardSound.write(0, 0x63, 0xF0), CardSound.write(1, 0xA0, 0x98), CardSound.write(20, 0xB0, 0x31)};
        CardSoundPayload music = travel(test, CardSoundPayload.of(BlockPos.ZERO, 100, CardSoundPayload.GO_ON, List.of(new CardSound(note, List.of()))));
        CardSoundPayload speech = travel(test, CardSoundPayload.of(BlockPos.ZERO, 100, CardSoundPayload.GO_ON,
                List.of(CardSound.NONE, new CardSound(new int[0], List.of(new CardSound.Piece(10, 12000, wave))))));
        test.assertTrue(Arrays.equals(music.writes(), note), "writes");
        test.assertTrue(speech.recordings().getFirst().delayMillis() == 60 && speech.recordings().getFirst().samples() == 600, "recordings");
        for (CardSoundPayload payload : List.of(music, speech)) {
            CardMixer mixer = new CardMixer();
            mixer.setLoudness(1);
            mixer.receive(payload);
            float[] second = new float[CardMixer.RATE];
            mixer.render(second);
            double peak = 0;
            for (float sample : second) {
                peak = Math.max(peak, Math.abs(sample));
            }
            test.assertTrue(peak > 0.1 && peak <= 1, "peak " + peak);
            mixer.receive(CardSoundPayload.of(BlockPos.ZERO, 120, CardSoundPayload.SILENCE, List.of()));
            mixer.render(second);
            test.assertTrue(Math.abs(second[second.length - 1]) < 0.001, "should be silent");
        }
        test.succeed();
    }

    /** A program that writes without a pause must not fill the network. */
    @GameTest(template = "empty")
    public static void busyProgramsSendOnlyTheResult(GameTestHelper test) {
        int[] writes = new int[20_000];
        for (int i = 0; i < writes.length; i++) {
            writes[i] = CardSound.write(i % 50, i % 256, i);
        }
        byte[] registers = new byte[CardSoundPayload.REGISTERS];
        registers[0xB0] = 0x31;
        CardSoundPayload news = CardSoundSender.news(BlockPos.ZERO, 0, List.of(new CardSound(writes, List.of())), registers);
        test.assertTrue(news.writes().length == 0 && Arrays.equals(news.registers(), registers), "should be a picture of the registers");
        test.succeed();
    }

    private static CardSoundPayload travel(GameTestHelper test, CardSoundPayload payload) {
        RegistryFriendlyByteBuf wire = new RegistryFriendlyByteBuf(Unpooled.buffer(), test.getLevel().registryAccess());
        CardSoundPayload.CODEC.encode(wire, payload);
        return CardSoundPayload.CODEC.decode(wire);
    }
}
