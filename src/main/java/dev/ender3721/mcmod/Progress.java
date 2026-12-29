package dev.ender3721.mcmod;

import java.math.BigInteger;
import java.util.Arrays;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.common.util.INBTSerializable;

/** One persistent wallet per player. Mining gestures and short-term rates are transient. */
public final class Progress implements INBTSerializable<CompoundTag> {
    final Supplies.Preview preview = new Supplies.Preview();
    private int stage;
    private BigInteger tempered = BigInteger.ZERO, extraThreat = BigInteger.ZERO;
    public final Tuning tuning = new Tuning();
    private int learned;
    private final int[] prepaid = new int[Talents.COUNT];
    boolean night, fireproof;
    int flightTicks, flightCooldown, surfaceCooldown, homeCooldown;
    boolean flightPaused; // Native creative flight takes over without spending a survival flight charge.
    private int focus;
    private int drive;
    private int timer;
    private int strike, guard, stride, blink;
    private boolean walk;
    private int miningMode;
    private int forged;
    private int hunted;
    private long milestones;
    boolean sandbox;
    int nextHunt = Economy.HUNT_INTERVAL;
    final Pursuits pursuits = new Pursuits();
    int searchCooldown;
    int domainCooldown;
    DomainEntry domainEntry;
    public DomainEntry domainEntry() { return domainEntry; }
    private int strikeFlash;
    void showStrike() { strikeFlash=64; dirty=true; }
    public boolean showingStrike() { return strikeFlash>0; }
    int domainSlot = -1;
    public final Exploration exploration = new Exploration();
    boolean siteLocated;
    int route;
    int selectedRoute;
    BlockPos destination;
    PortalSite portal;
    String dimension = "";
    boolean finishing;
    int resultCode;
    int resultIndex;
    int receipt;
    int resultQuantity;
    private final DustLedger wallet=new DustLedger();
    // Only the permanent attachment is saved to disk. The round wallet never
    // inherits a player's savings or permanent abilities.
    CompoundTag vault;
    CompoundTag unclaimed=new CompoundTag();
    Progress live;
    int phase, restTicks, bossId, echoes;
    public int echoes() { return echoes; }
    BigInteger frozen=BigInteger.ZERO;
    public boolean inTrial() { return phase!=0; }
    public int phase() { return phase; }
    public int bossId() { return bossId; }
    public int restTicks() { return restTicks; }
    public BigInteger frozen() { return frozen; }
    public Economy.Price price(Economy.Skill skill) {
        var normal=skill.price(level(skill));
        return normal!=null && inTrial()?new Economy.Price(normal.stage(),normal.dust()):normal;
    }
    Progress beginRound(int number,int id,int rest) {
        var fresh=new Progress();
        fresh.receipt=(live==null?receipt:live.receipt)+1;
        fresh.phase=number;
        fresh.restTicks=rest;
        fresh.bossId=id;
        fresh.domainSlot=domainSlot;
        fresh.frozen=balance();
        fresh.sandbox=true;
        fresh.dirty=true;
        live=fresh;
        return fresh;
    }
    private long output;
    private int built;
    private boolean introSeen;
    boolean coreGift;
    long dragonRewardTick=Long.MIN_VALUE;

    private final BigInteger[] production=new BigInteger[10];
    public Progress() { Arrays.fill(production,BigInteger.ZERO); }
    private int bucket;
    private BigInteger lastTenSeconds=BigInteger.ZERO;
    // Tenths of dust per second. Running mills contribute once per half-second.
    // No chunk scans or persistent machine references are needed.
    private double pendingRate, pendingBoost;
    private long baseRate, boostRate;
    private boolean dirty;
    private long lastOrder = Long.MIN_VALUE;

    BlockPos digging;
    Block diggingBlock;
    BlockPos aimed;
    Direction face;
    boolean sweeping;
    BlockPos breaking;
    long breakTime;
    int breakDepth;
    int diggingTicks;
    int scraped;
    long nextHint;
    public boolean openRequested;
    public boolean openCompass;

    static Progress root(Player player) { return player.getData(McMod.PROGRESS); }
    public static Progress of(Player player) {
        var state=root(player);
        return state.live==null ? state : state.live;
    }
    void refreshEquipment(Player player) {
        var amount=Reforging.equipped(player);
        if (!amount.equals(wallet.bonus)) { wallet.bonus=amount; dirty=true; }
    }

    public int stage() { return stage; }
    public long dust() { return DustLedger.view(wallet.balance); }
    public BigInteger balance() { return wallet.balance; }
    public BigInteger dustBonus() { return wallet.bonus; }
    public BigInteger afterBonus(long amount) { return wallet.preview(amount); }
    public long lifetime() { return DustLedger.view(wallet.lifetime); }
    public BigInteger lifetimeExact() { return wallet.lifetime; }
    public long output() { return output; }
    public int built() { return built; }
    public int timer() { return timer; }
    public int boost() { return Economy.boost(stage, timer); }
    public int handYield() { return Economy.handYield(focus, stage, timer); }
    public int machineYield() { return Economy.machineYield(drive, stage, timer); }
    public BigInteger recentExact() { return lastTenSeconds; }
    public BigInteger forecastExact(boolean boosted) { return afterBonus(boosted ? boostRate : baseRate); }
    public BigInteger forecastExact() { return forecastExact(boost() > 1); }
    public static BigInteger netOf(BigInteger gross, int perSecond) {
        return gross.subtract(BigInteger.valueOf(10L*perSecond));
    }
    public BigInteger netExact() { return netOf(forecastExact(),upkeep()); }
    // Bounded views used by older integrations. The UI uses exact tenths,
    // subtracts upkeep and converts to per-second units before displaying +∞.
    public long recentProduction() { return DustLedger.view(recentExact()); }
    public long forecast(boolean boosted) { return DustLedger.view(forecastExact(boosted)); }
    public long forecast() { return forecast(boost() > 1); }
    public long netRate() { return DustLedger.view(netExact()); }

    void sampleMill(Economy.Line line, Economy.Mode mode, int stock, int bonus) {
        int units = 1 << drive;
        double scale = (100 + bonus) / (10.0 * line.seconds);
        pendingRate += Economy.batch(line, mode, units, stock).dust() * scale;
        pendingBoost += Economy.batch(line, mode, 4 * units, stock).dust() * scale;
    }
    public int blink() { return blink; }
    public boolean wide() { return miningMode>0 && stage>=Economy.AREA_STAGE; }
    public int miningMode(Player p) {
        if (!wide()) return 0;
        return miningMode>1 && !Gear.finalTool(p.getMainHandItem()) ? 0 : miningMode;
    }
    void toggleArea(Player p) {
        if (stage<Economy.AREA_STAGE) return;
        miningMode=(miningMode(p)+1)%(Gear.finalTool(p.getMainHandItem())?4:2);
        dirty=true;
    }
    public boolean walking() { return walk; }
    public int forged() { return forged; }
    public int hunted() { return hunted; }
    public int pursuing() { return pursuits.size(); }
    public int nextHunt() { return nextHunt; }
    public boolean sandbox() { return sandbox; }
    public int selectedRoute() { return selectedRoute; }
    public int searchCooldown() { return searchCooldown; }
    public int domainSlot() { return domainSlot; }
    public int route() { return route; }
    public BlockPos destination() { return destination; }
    public PortalSite portal() { return portal; }
    public String dimension() { return dimension; }
    public int receipt() { return receipt; }
    public int resultCode() { return resultCode; }
    public int resultQuantity() { return resultQuantity; }
    public int resultIndex() { return resultIndex; }
    public boolean has(Deed deed) { return (milestones & (1L << deed.ordinal())) != 0; }
    public BigInteger tempered() { return tempered; }
    public BigInteger threatRating() {
        int base = Economy.threat(stage, drive, strike, guard, stride, has(Deed.DRAGON));
        return stage < Tempering.UNLOCK ? BigInteger.valueOf(base) : extraThreat.add(BigInteger.valueOf(base));
    }
    public int threat() { return threatRating().min(BigInteger.valueOf(Integer.MAX_VALUE)).intValue(); }
    public boolean night() { return night; }
    public boolean fireproof() { return fireproof; }
    public int flightTicks() { return flightTicks; }
    public int flightCooldown() { return flightCooldown; }
    public int homeCooldown() { return homeCooldown; }
    public int surfaceCooldown() { return surfaceCooldown; }

    public boolean learned(int id) {
        return id == Talents.TEMPER ? tempered.signum() > 0
                : AbilityCost.valid(id) && (learned & (1 << id)) != 0;
    }
    public boolean eligible(int id) { return AbilityCost.eligible(id, stage, stride); }

    boolean learn(int id, int expectedReceipt) {
        if (expectedReceipt != receipt || !eligible(id) || learned(id)) return false;
        var quote = AbilityCost.of(id);
        if (dust() < quote.unlock()) return false;
        if (id == Talents.TEMPER) return temper(1, expectedReceipt);
        spend(quote.unlock());
        learned |= 1 << id;
        return true;
    }

    public boolean running(int id) {
        return switch (id) {
            case Talents.NIGHT -> night;
            case Talents.FIRE -> fireproof;
            case Talents.FLIGHT -> flightTicks > 0 && !flightPaused;
            case Talents.BURST -> boost() > 1;
            default -> false;
        };
    }

    public int cooldown(int id) {
        if (running(id)) return 0; // switching off is always free
        return switch (id) {
            case Talents.FLIGHT -> flightCooldown;
            case Talents.SURFACE -> surfaceCooldown;
            case Talents.HOME -> homeCooldown;
            case Talents.BLINK -> blink;
            case Talents.BURST -> timer;
            default -> 0;
        };
    }

    public int upkeep() {
        int rate = 0;
        for (int id = 1; id < Talents.COUNT; ++id)
            if (running(id)) rate += AbilityCost.of(id).perSecond();
        return rate;
    }

    public int useCost(int id) { return running(id) ? 0 : AbilityCost.of(id).start(); }
    public boolean ready(int id) {
        return learned(id) && eligible(id) && cooldown(id) == 0 && dust() >= useCost(id);
    }

    // Check the balance before a cast, debit only once the action succeeds.
    void payUse(int id, int price) {
        if (price > 0) spend(price);
        prepaid[id] = price > 0 && AbilityCost.of(id).perSecond() > 0 ? 20 : 0;
    }

    boolean maintain(int id) {
        if (!learned(id) || !eligible(id)) return false;
        if (prepaid[id] == 0) {
            int rate = AbilityCost.of(id).perSecond();
            if (dust() < rate) return false;
            payUse(id, rate);
        }
        --prepaid[id];
        return true;
    }

    private void setTempered(BigInteger level) {
        if (tempered.equals(level)) return;
        tempered = level;
        extraThreat = Tempering.extraThreat(tempered);
    }

    boolean temper(int quantity, int expectedReceipt) {
        if (stage < Tempering.UNLOCK || expectedReceipt != receipt) return false;
        long price = Tempering.quote(tempered, quantity);
        if (price==Tempering.TOO_EXPENSIVE || price > dust()) return false;
        spend(price);
        setTempered(tempered.add(BigInteger.valueOf(quantity)));
        resultQuantity = quantity;
        return true;
    }
    public boolean digging(BlockPos pos) { return pos.equals(digging); }
    public int scraped() { return scraped; }

    public int level(Economy.Skill skill) {
        return switch (skill) {
            case ARM -> stage;
            case FOCUS -> focus;
            case DRIVE -> drive;
            case STRIKE -> strike;
            case GUARD -> guard;
            case STRIDE -> stride;
        };
    }

    void earn(long amount) {
        wallet.earn(amount);
        dirty = true;
    }

    // Fixed denomination, credited to the current wallet only.
    void redeem(DustBottle bottle) {
        wallet.deposit(BigInteger.valueOf(bottle.amount()));
        dirty = true;
    }

    public void produce(int items, long amount) {
        var credited=wallet.earn(amount);
        output = Economy.credit(output, items);
        production[bucket]=production[bucket].add(credited);
        dirty=true;
    }

    void spend(long amount) { spend(BigInteger.valueOf(amount)); }
    void spend(BigInteger amount) {
        wallet.spend(amount);
        dirty=true;
    }

    void advance(Economy.Skill skill) {
        switch (skill) {
            case ARM -> {
                stage++;
                stopDigging();
                if (stage == 2) nextHunt = 90 * 20;
                if (stage == Economy.MAX_STAGE && boost() == 1) timer = 0;
            }
            case FOCUS -> focus++;
            case DRIVE -> drive++;
            case STRIKE -> strike++;
            case GUARD -> guard++;
            case STRIDE -> { stride++; applyTiming(Talents.BLINK,0); }
        }
        dirty = true;
    }

    void mark(Deed deed) { milestones |= 1L << deed.ordinal(); dirty = true; }
    void forge(int count) { forged = Math.clamp((long) forged + count, 0, Integer.MAX_VALUE); dirty = true; }
    void hunt() { if (hunted < Integer.MAX_VALUE) hunted++; dirty = true; }
    void blinkUsed() { blink = recovery(Talents.BLINK); dirty = true; }
    void toggleWalk() { walk = !walk; dirty = true; }
    void changed() { dirty = true; }
    void receipt(int action, int index) { resultCode = action; resultIndex = index; receipt++; dirty = true; }

    void machineBuilt() {
        if (built < Integer.MAX_VALUE) built++;
        dirty = true;
    }

    boolean acceptOrder(long tick) {
        if (lastOrder == tick) return false;
        lastOrder = tick;
        return true;
    }

    public int recovery(int id) {
        if (id == Talents.BURST && stage == Economy.MAX_STAGE) return 0;
        return tuning.cooldown(id,stride);
    }

    // Keep active seconds above the vanilla 60-second divider. At expiration,
    // snap to the purchased cooldown. A core also clears an existing wait.
    private static final int BOOST_LINE = Economy.RECHARGE_TICKS - Economy.BOOST_TICKS;
    void setBoost(boolean on) {
        timer = on ? BOOST_LINE + tuning.duration(Talents.BURST) : recovery(Talents.BURST);
        dirty = true;
    }

    void applyTiming(int id,int addedTime) {
        int limit=recovery(id);
        switch(id) {
            case Talents.BLINK -> blink=Math.min(blink,limit);
            case Talents.SURFACE -> surfaceCooldown=Math.min(surfaceCooldown,limit);
            case Talents.HOME -> homeCooldown=Math.min(homeCooldown,limit);
            case Talents.FLIGHT -> {
                flightCooldown=Math.min(flightCooldown,limit);
                if(flightTicks>0) flightTicks+=addedTime;
            }
            case Talents.BURST -> timer=boost()>1 ? timer+addedTime : Math.min(timer,limit);
        }
        dirty=true;
    }

    boolean firstVisit() {
        if (introSeen) return false;
        introSeen = true;
        return true;
    }

    void stopDigging() {
        if (digging != null) dirty = true;
        digging = null;
        diggingBlock = null;
        finishing = false;
        diggingTicks = 0;
        if (scraped != 0) dirty = true;
        scraped = 0;
    }

    boolean tick(long tick) {
        if (domainCooldown>0) domainCooldown--;
        if (strikeFlash>0 && --strikeFlash==0) dirty=true;
        if (blink > 0 && --blink % 10 == 0) dirty = true;
        if (searchCooldown > 0 && --searchCooldown % 20 == 0) dirty = true;
        if (timer > 0 && stage < Economy.MAX_STAGE) {
            if (--timer == BOOST_LINE) setBoost(false);
            if (timer % 20 == 0) dirty = true;
        }
        // Read between samples, after all dimensions have ticked. Rounding only
        // once keeps small mills from adding a systematic per-machine error.
        if (tick % 10 == 5) {
            long next = Math.round(pendingRate);
            long nextBoost = Math.round(pendingBoost);
            if (next != baseRate || nextBoost != boostRate) dirty = true;
            baseRate = next;
            boostRate = nextBoost;
            pendingRate = pendingBoost = 0;
        }
        if (tick % 20 == 0) {
            var current=Arrays.stream(production).reduce(BigInteger.ZERO,BigInteger::add);
            if (!current.equals(lastTenSeconds)) dirty = true;
            lastTenSeconds = current;
            bucket = (bucket + 1) % production.length;
            production[bucket] = BigInteger.ZERO;
        }
        return dirty && tick % 4 == 0;
    }

    CompoundTag snapshot(HolderLookup.Provider provider, boolean open) {
        CompoundTag tag = serializeNBT(provider);
        tag.putInt("domain_slot",domainSlot);
        if (domainEntry!=null) {
            tag.putLong("domain_start",domainEntry.start());
            tag.putBoolean("domain_mills",domainEntry.moveMills());
        }
        if (strikeFlash>0) tag.putInt("strike_flash",strikeFlash);
        tag.putInt("scraped", scraped);
        tag.putBoolean("flight_paused",flightPaused);
        tag.putInt("search", searchCooldown);
        if (digging != null) tag.putLong("digging", digging.asLong());
        tag.putBoolean("sandbox", sandbox);
        tag.putInt("last_action", resultCode);
        tag.putInt("last_index", resultIndex);
        tag.putInt("receipt", receipt);
        tag.putInt("quantity", resultQuantity);
        tag.remove("trial_vault");
        tag.remove("trial_returns");
        tag.putInt("trial_phase",phase);
        tag.putInt("trial_rest",restTicks);
        if (inTrial()) tag.putInt("trial_entity",bossId);
        if (echoes>0) tag.putInt("trial_echoes",echoes);
        if (inTrial()) DustLedger.put(tag,"trial_frozen",frozen);
        DustLedger.put(tag,"recent",lastTenSeconds);
        DustLedger.put(tag,"refined_bonus",wallet.bonus);
        tag.putLong("forecast", baseRate);
        tag.putLong("forecast_boost", boostRate);
        tag.putBoolean("open", open);
        dirty = false;
        return tag;
    }

    void applySnapshot(HolderLookup.Provider provider, CompoundTag tag) {
        deserializeNBT(provider, tag);
        strikeFlash=tag.getInt("strike_flash");
        domainSlot = tag.contains("domain_slot") ? tag.getInt("domain_slot") : -1;
        domainEntry = tag.contains("domain_start")
                ? new DomainEntry(tag.getLong("domain_start"),tag.getBoolean("domain_mills")) : null;
        scraped = tag.getInt("scraped");
        flightPaused = tag.getBoolean("flight_paused");
        searchCooldown = tag.getInt("search");
        digging = tag.contains("digging") ? BlockPos.of(tag.getLong("digging")) : null;
        sandbox = tag.getBoolean("sandbox");
        resultCode = tag.getInt("last_action");
        resultIndex = tag.getInt("last_index");
        receipt = tag.getInt("receipt");
        resultQuantity = tag.getInt("quantity");
        phase=tag.getInt("trial_phase");
        restTicks=tag.getInt("trial_rest");
        bossId=tag.getInt("trial_entity");
        echoes=tag.getInt("trial_echoes");
        frozen=DustLedger.read(tag,"trial_frozen");
        lastTenSeconds=DustLedger.read(tag,"recent");
        wallet.bonus=DustLedger.read(tag,"refined_bonus");
        baseRate = tag.getLong("forecast");
        boostRate = tag.getLong("forecast_boost");
        openRequested |= tag.getBoolean("open");
    }

    @Override
    public CompoundTag serializeNBT(HolderLookup.Provider provider) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("stage", stage);
        tag.putString("tempered", tempered.toString());
        tuning.write(tag);
        tag.putInt("abilities", learned);
        tag.putIntArray("prepaid", prepaid.clone());
        tag.putBoolean("night", night);
        tag.putBoolean("fireproof", fireproof);
        tag.putInt("flight", flightTicks);
        tag.putInt("flight_cd", flightCooldown);
        tag.putInt("surface_cd", surfaceCooldown);
        tag.putInt("home_cd", homeCooldown);
        tag.putInt("focus", focus);
        tag.putInt("drive", drive);
        tag.putInt("timer", timer);
        wallet.save(tag);
        if (vault!=null) tag.put("trial_vault",vault.copy());
        if (!unclaimed.isEmpty()) tag.put("trial_returns",unclaimed.copy());
        tag.putLong("output", output);
        tag.putInt("built", built);
        tag.putBoolean("intro", introSeen);
        tag.putBoolean("dragon_core", coreGift);
        tag.putInt("strike", strike);
        tag.putInt("guard", guard);
        tag.putInt("stride", stride);
        tag.putInt("blink", blink);
        tag.putBoolean("walk", walk);
        tag.putBoolean("wide", wide());
        tag.putInt("mining_mode",miningMode);
        tag.putInt("forged", forged);
        tag.putInt("hunted", hunted);
        tag.putLong("milestones", milestones);
        tag.putInt("next_hunt", nextHunt);
        pursuits.save(tag);
        exploration.save(tag);
        tag.putBoolean("site_located",siteLocated);
        tag.putInt("route", route);
        tag.putInt("selected_route", selectedRoute);
        if (destination != null) tag.putLong("target", destination.asLong());
        if (route == Compass.RUIN && portal != null) portal.save(tag);
        tag.putString("dimension", dimension);
        return tag;
    }

    @Override
    public void deserializeNBT(HolderLookup.Provider provider, CompoundTag tag) {
        stage = Math.clamp(tag.getInt("stage"), 0, Economy.MAX_STAGE);
        setTempered(Tempering.parse(tag.getString("tempered")));
        // Saves from before paid powers keep their purchased tempering, with
        // no automatic grants or bills. Login separately revokes old flight.
        tuning.read(tag);
        learned = tag.getInt("abilities") & ((1 << Talents.COUNT) - 2);
        int[] remaining = tag.getIntArray("prepaid");
        for (int i = 0; i < prepaid.length; ++i)
            prepaid[i] = i < remaining.length ? Math.clamp(remaining[i], 0, 20) : 0;
        night = learned(Talents.NIGHT) && tag.getBoolean("night");
        fireproof = learned(Talents.FIRE) && tag.getBoolean("fireproof");
        flightTicks = Math.clamp(tag.getInt("flight"), 0, tuning.duration(Talents.FLIGHT));
        flightCooldown = learned(Talents.FLIGHT) ? Math.clamp(tag.getInt("flight_cd"), 0, recovery(Talents.FLIGHT)) : 0;
        homeCooldown = learned(Talents.HOME) ? Math.clamp(tag.getInt("home_cd"), 0, recovery(Talents.HOME)) : 0;
        surfaceCooldown = learned(Talents.SURFACE) ? Math.clamp(tag.getInt("surface_cd"), 0, recovery(Talents.SURFACE)) : 0;
        focus = Math.clamp(tag.getInt("focus"), 0, Economy.MAX_FOCUS);
        drive = Math.clamp(tag.getInt("drive"), 0, Economy.MAX_DRIVE);
        timer = learned(Talents.BURST) ? Math.clamp(tag.getInt("timer"), 0, BOOST_LINE+tuning.duration(Talents.BURST)) : 0;
        if (boost() == 1) timer = Math.min(timer,recovery(Talents.BURST));
        wallet.load(tag);
        vault=tag.contains("trial_vault",10)?tag.getCompound("trial_vault").copy():null;
        unclaimed=tag.getCompound("trial_returns").copy();
        output = Math.clamp(tag.getLong("output"), 0L, Economy.MAX_DUST);
        built = Math.max(0, tag.getInt("built"));
        introSeen = tag.getBoolean("intro");
        coreGift = tag.getBoolean("dragon_core");
        strike = Math.clamp(tag.getInt("strike"), 0, Economy.MAX_STAT);
        guard = Math.clamp(tag.getInt("guard"), 0, Economy.MAX_STAT);
        stride = Math.clamp(tag.getInt("stride"), 0, Economy.MAX_STAT);
        blink = learned(Talents.BLINK) ? Math.clamp(tag.getInt("blink"), 0, recovery(Talents.BLINK)) : 0;
        walk = tag.getBoolean("walk");
        miningMode=stage<Economy.AREA_STAGE ? 0 : tag.contains("mining_mode") ?
                Math.clamp(tag.getInt("mining_mode"),0,3) : tag.getBoolean("wide")?1:0;
        forged = Math.max(0, tag.getInt("forged"));
        hunted = Math.max(0, tag.getInt("hunted"));
        milestones = tag.getLong("milestones");
        nextHunt = tag.contains("next_hunt") ? Math.clamp(tag.getInt("next_hunt"), 0, Economy.HUNT_INTERVAL)
                : Economy.HUNT_INTERVAL;
        if (!tag.contains("pursuits") && stage >= 2)
            nextHunt = tag.getInt("call_time") > 0 ? 0 : Math.min(nextHunt, 90 * 20);
        pursuits.read(tag);
        exploration.load(tag);
        siteLocated = tag.getBoolean("site_located");
        route = Math.clamp(tag.getInt("route"), 0, Compass.DESTINATIONS - 1);
        selectedRoute = Math.clamp(tag.getInt("selected_route"), 0, Compass.DESTINATIONS - 1);
        destination = tag.contains("target") ? BlockPos.of(tag.getLong("target")) : null;
        portal = route == Compass.RUIN && destination != null ? PortalSite.read(tag, destination) : null;
        dimension = tag.getString("dimension");
    }
}
