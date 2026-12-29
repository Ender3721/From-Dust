package dev.ender3721.mcmod;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.Music;
import net.minecraft.sounds.SoundSource;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.client.event.sound.PlayStreamingSourceEvent;

import static dev.ender3721.mcmod.Playtest.*;
import static dev.ender3721.mcmod.TrialCheck.*;
import static dev.ender3721.mcmod.MeridianMusic.*;

/** Exercise the actual mixer without sending sound to a physical device. */
final class ScoreCheck {
    private record Track(SoundInstance sound, com.mojang.blaze3d.audio.Channel channel) {
        boolean playing() { return channel.playing(); }
        net.minecraft.resources.ResourceLocation id() { return sound.getLocation(); }
    }
    private static final List<Track> streams = new CopyOnWriteArrayList<>();
    private static volatile int peak;

    private static void streaming(PlayStreamingSourceEvent e) {
        if (e.getSound().getSource()==SoundSource.MUSIC) {
            streams.add(new Track(e.getSound(), e.getChannel()));
            peak=Math.max(peak,(int)streams.stream().filter(Track::playing).count());
            log("stream "+e.getSound().getLocation()+" gain "+e.getSound().getVolume());
        }
    }

    private static void expect(Music cue, int starts) {
        var id=cue.getEvent().value().getLocation();
        var active=streams.stream().filter(Track::playing).toList();
        var d=Progress.of(mc.player);
        log("mixer "+id+" selected="+mc.getMusicManager().isPlayingMusic(cue)
                +" phase="+d.phase()+" time="+d.restTicks()+" tick="+ticks+" starts="+streams.size()
                +" channels="+active.stream().map(Track::id).toList()+" volumes="
                +mc.options.getSoundSourceVolume(SoundSource.MASTER)+"/"+mc.options.getSoundSourceVolume(SoundSource.MUSIC));
        require(mc.getMusicManager().isPlayingMusic(cue) && active.size()==1 && active.getFirst().id().equals(id)
                && streams.stream().filter(x->owns(x.id())).count()==starts,
                "one music stream "+id+" after "+starts+" trial starts");
    }

    static void tick() {
        if(state!=2)return;
        switch(ticks) {
            case 1 -> {
                var devices=mc.getSoundManager().getAvailableSoundDevices();
                log("test output "+devices);
                require("null".equals(System.getenv("ALSOFT_DRIVERS")) && !devices.isEmpty()
                        && devices.stream().allMatch(s->s.contains("No Output")), "isolated null audio device");
                NeoForge.EVENT_BUS.addListener(ScoreCheck::streaming);
                mc.options.getSoundSourceOptionInstance(SoundSource.MASTER).set(.4);
                server(TrialCheck::enter);
            }
            case 35 -> server(p->{ arrive(p);summon(p); });
            case 66 -> {
                expect(PREPARE,1);
                if(mc.screen!=null)mc.screen.onClose();
                server(p->{ checkStart(p,true);WavesCheck.approach(p,5); });
            }
            case 79 -> server(p->{
                var list=WavesCheck.echoes(p);
                require(list.size()==4,"four final echoes");
                for(var e:list) WavesCheck.kill(p,e);
                require(!boss.resting(),"last echo wakes clock before music change");
            });
            case 106 -> {
                expect(BATTLE,2);
                server(p->{boss.setHealth(500);FinalTrial.round(p,boss,2);});
            }
            case 135 -> {
                expect(PREPARE,3);
                if(mc.screen!=null)mc.screen.onClose();
                mc.options.getSoundSourceOptionInstance(SoundSource.MUSIC).set(0.0);
            }
            case 158 -> {
                require(!mc.getMusicManager().isPlayingMusic(PREPARE) && streams.stream().noneMatch(Track::playing),"music slider mutes the trial");
                mc.options.getSoundSourceOptionInstance(SoundSource.MUSIC).set(1.0);
            }
            case 185 -> {
                expect(PREPARE,4);
                // Full reload reads options.txt again. Persist the private null-output mix first.
                mc.options.save();
                mc.reloadResourcePacks();
            }
            case 225 -> {
                expect(PREPARE,5);
                require(streams.getLast().sound().getSound().shouldStream(),"music resumes streaming on resource reload");
                server(p->Progress.of(p).restTicks=2);
            }
            case 254 -> {
                expect(FINALE,6);
                server(p->require(FinalTrial.abort(p),"trial exits during second track"));
            }
            case 287 -> {
                require(peak==1,"one physical music channel throughout all switches and reload");
                require(streams.stream().noneMatch(x->owns(x.id()) && x.playing()),
                        "no trial music after exit");
                require(!mc.getMusicManager().isPlayingMusic(FINALE),"vanilla music selection restored");
                mc.options.getSoundSourceOptionInstance(SoundSource.MASTER).set(0.0);
                mc.options.save();
                finish();
            }
        }
    }
}
