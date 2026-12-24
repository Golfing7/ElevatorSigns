package com.golfing8.elevatorsigns.signhandler;

import com.golfing8.elevatorsigns.ElevatorSignsRevamped;
import com.golfing8.elevatorsigns.Version;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.block.BlockFace;
import org.bukkit.util.Vector;
import org.bukkit.block.Sign;
import org.bukkit.Location;
import org.bukkit.material.Openable;
import org.bukkit.Material;
import org.bukkit.block.Block;
import java.util.Map;
import org.bukkit.inventory.ItemStack;
import org.bukkit.Bukkit;
import com.golfing8.elevatorsigns.Color;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import com.golfing8.elevatorsigns.config.annotation.Configurable;
import com.golfing8.elevatorsigns.config.ConfigManager;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import org.bukkit.event.EventHandler;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.command.CommandExecutor;
import org.bukkit.event.Listener;

public abstract class SignHandler implements Listener, CommandExecutor
{
    private final Map<UUID, Long> recentTries = new ConcurrentHashMap<UUID, Long>();
    //Keyed by world,x,y,z of the sign block. Only lives in memory, cleared on restart.
    private final Map<String, ElevatorLife> elevatorLives = new ConcurrentHashMap<String, ElevatorLife>();
    private final AtomicLong lastLifeCleanup = new AtomicLong();
    private ConfigManager configManager;
    // two messages (down and up)
    @Configurable(path = "messages.use.", name = "up")
    protected String useMessageUp;
    @Configurable(path = "messages.use.", name = "down")
    protected String useMessageDown;
    @Configurable(path = "messages.", name = "create")
    protected String createMessage;
    @Configurable(path = "sounds.", name = "use")
    protected String onUseSound;
    @Configurable(path = "sounds.", name = "create")
    protected String onCreateSound;
    @Configurable(path = "messages.", name = "invalid-location")
    protected String invalidLocationMessage;
    @Configurable(path = "messages.", name = "no-permission-use")
    protected String noPermissionUseMessage;
    @Configurable(path = "messages.", name = "no-permission-create")
    protected String noPermissionCreateMessage;
    @Configurable(path = "messages.", name = "invalid-sign")
    protected String invalidSignMessage;
    @Configurable(path = "permissions.", name = "create")
    protected String createPermission;
    @Configurable(path = "permissions.", name = "use-up")
    protected String usePermissionUp;
    @Configurable(path = "permissions.", name = "use-down")
    protected String usePermissionDown;
    @Configurable(path = "permissions.", name = "reload")
    protected String reloadPermission;
    @Configurable(name = "elevator-line-format")
    protected String elevatorLineFormat;
    @Configurable(name = "up-keyword")
    protected String elevatorUpFormat;
    @Configurable(name = "down-keyword")
    protected String elevatorDownFormat;
    @Configurable(name = "match-updown-lowercase")
    protected boolean matchLowercase;
    @Configurable(name = "floors-enabled")
    protected boolean floorsEnabled;
    @Configurable(name = "max-distance-away")
    protected double maxDistance;
    @Configurable(path = "lives.", name = "enabled")
    protected boolean livesEnabled;
    @Configurable(path = "lives.", name = "amount")
    protected int livesAmount;
    @Configurable(path = "lives.", name = "break-on-empty")
    protected boolean livesBreakOnEmpty;
    @Configurable(path = "lives.", name = "cooldown-seconds")
    protected int livesCooldownSeconds;
    @Configurable(path = "lives.", name = "regenerate-seconds")
    protected int livesRegenerateSeconds;
    @Configurable(path = "messages.", name = "lives-remaining")
    protected String livesRemainingMessage;
    @Configurable(path = "messages.", name = "lives-broken")
    protected String livesBrokenMessage;
    @Configurable(path = "messages.", name = "lives-cooldown")
    protected String livesCooldownMessage;
    
    protected void sendSound(Player player, String sound) {
        if (sound == null || sound.isEmpty()) {
            return;
        }
        String[] split = sound.split(":");
        try {
            player.playSound(player.getLocation(), Sound.valueOf(split[0]), Float.parseFloat(split[1]), Float.parseFloat(split[2]));
        }
        catch (IllegalArgumentException ex) {}
    }
    
    protected boolean checkPermission(Player player, String toCheck) {
        return toCheck == null || toCheck.isEmpty() || player.hasPermission(toCheck);
    }
    
    protected void msg(Player player, String toInform) {
        if (toInform == null || toInform.isEmpty()) {
            return;
        }
        player.sendMessage(Color.c(toInform));
    }

    private boolean recentlyTried(UUID uuid, long now) {
        final AtomicBoolean recentlyTried = new AtomicBoolean();
        this.recentTries.compute(uuid, (key, lastTry) -> {
            if (lastTry != null && now - lastTry < 1000L) {
                recentlyTried.set(true);
                return lastTry;
            }
            return now;
        });
        return recentlyTried.get();
    }
    
    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        this.recentTries.remove(event.getPlayer().getUniqueId());
    }

    public SignHandler(Plugin plugin) {
        Bukkit.getServer().getPluginManager().registerEvents(this, plugin);
        this.configManager = new ConfigManager(this, plugin);
        this.configManager.reloadConfig();
    }

    /**
     * We use this method instead of the isPassable method in newer versions so that we can retain backwards compat.
     * @param block the block to check
     * @return true if the block is passable, false if not.
     */
    protected boolean blockIsPassable(Block block) {
        Material material = block.getType();
        if (material == Material.AIR) {
            return true;
        }
        if (block.isLiquid()) {
            return true;
        }
        if (!material.isBlock()) {
            return true;
        }
        if (material.toString().equals("GRASS_BLOCK") || material.toString().equals("GRASS_PATH")) {
            return false;
        }
        //Works for 1.18 servers.
        if (material.toString().contains("VOID_AIR") || material.toString().contains("GRASS")) {
            return true;
        }
        String name = material.name();
        if (block.getState() instanceof Openable) {
            Openable openable = (Openable)block.getState();
            return openable.isOpen();
        }
        return name.contains("BANNER") || name.contains("SIGN") || name.contains("FLOWER") || name.contains("DOOR");
    }
    
    protected SignInfo fromSign(Location from, UUID uuid, Block block) {
        //Not a sign?
        if (!block.getType().toString().contains("SIGN")) {
            return null;
        }
        Vector signLoc = block.getLocation().add(0.5, 0.5, 0.5).toVector();

        Vector playerLoc = from.toVector();

        double distance = signLoc.distance(playerLoc);

        //Too far away?
        if (distance > this.maxDistance) {
            return null;
        }

        //Clicking too fast?
        if (this.recentlyTried(uuid, System.currentTimeMillis())) {
            return null;
        }

        Sign sign = (Sign)block.getState();
        SignInfo signInfo;
        try {
            //Valid sign?
            signInfo = new SignInfo(sign, this.floorsEnabled);
        }
        catch (IllegalStateException | IllegalArgumentException ex2) {
            return null;
        }
        return signInfo;
    }

    /**
     * Gets the max world height of the world provided by the location.
     * @param location the location to get the world from
     * @return the max world height
     */
    private int getMaxWorldHeight(Location location)
    {
        return location.getWorld().getMaxHeight();
    }

    /**
     * Gets the min world height of the world provided by the location.
     * If we're on or after 1.18, we use the getMinHeight method, if not, we know it's 1.
     * @param location the location of the world we're in.
     * @return the min height.
     */
    private int getMinWorldHeight(Location location)
    {
        return ElevatorSignsRevamped.getRunningVersion().isAtOrAfter(Version.v1_18) ? location.getWorld().getMinHeight() : 1;
    }


    protected Location getLocation(SignInfo signInfo) {
        switch (signInfo.getDirection()) {
            case UP: {
                return this.getUp(signInfo);
            }
            case DOWN: {
                return this.getDown(signInfo);
            }
            default: {
                return null;
            }
        }
    }

    /**
     * Gets the next valid location from a sign's information going up.
     * @param signInfo the sign information.
     * @return the next valid location. (Null if not valid)
     */
    private Location getUp(SignInfo signInfo) {
        Location mainLoc = signInfo.getSignLocation();
        Block lastFloor = null;
        int sinceLastFloor = 0;
        Location toReturn = null;
        for (int z = 1; z <= signInfo.getSpaces(); ++z) {
            toReturn = null;
            for (int y = mainLoc.getBlockY(); y <= getMaxWorldHeight(mainLoc); ++y) {
                Block blockAt = mainLoc.getWorld().getBlockAt(mainLoc.getBlockX(), y, mainLoc.getBlockZ());

                boolean b = this.blockIsPassable(blockAt);
                if (!b) {
                    sinceLastFloor = 0;
                    lastFloor = blockAt;
                }
                else if (lastFloor != null) {
                    if (++sinceLastFloor >= 2) {
                        sinceLastFloor = 0;
                        lastFloor = null;
                        mainLoc = blockAt.getLocation();
                        toReturn = blockAt.getLocation().add(0.5, -1.0, 0.5);
                        break;
                    }
                }
            }
        }
        return toReturn;
    }

    /**
     * Gets the next valid location from a sign's information going down.
     * @param signInfo the sign information.
     * @return the next valid location. (Null if not valid)
     */
    private Location getDown(SignInfo signInfo) {
        Location mainLoc = signInfo.getSignLocation();
        Block lastCeiling = null;
        int sinceLastCeiling = 0;
        Location toReturn = null;
        for (int z = 1; z <= signInfo.getSpaces(); ++z) {
            toReturn = null;
            for (int y = mainLoc.getBlockY(); y > getMinWorldHeight(mainLoc); --y) {
                Block blockAt = mainLoc.getWorld().getBlockAt(mainLoc.getBlockX(), y, mainLoc.getBlockZ());
                boolean b = this.blockIsPassable(blockAt);
                if (!b) {
                    sinceLastCeiling = 0;
                    lastCeiling = blockAt;
                }
                else if (lastCeiling != null) {
                    if (++sinceLastCeiling >= 2 && !this.blockIsPassable(blockAt.getRelative(BlockFace.DOWN))) {
                        sinceLastCeiling = 0;
                        lastCeiling = null;
                        toReturn = blockAt.getLocation().add(0.5, 0.0, 0.5);
                        mainLoc = blockAt.getLocation();
                        break;
                    }
                }
            }
        }
        return toReturn;
    }

    /**
     * Checks if the block provided is an elevator sign.
     * @param block the block to check.
     * @return true if the block is an elevator sign, false if not.
     */
    protected boolean isElevatorSign(Block block) {
        if (block == null || !block.getType().toString().contains("SIGN")) {
            return false;
        }
        Sign sign;
        try {
            sign = (Sign) block.getState();
        }
        catch (ClassCastException ex) {
            return false;
        }
        try {
            new SignInfo(sign, this.floorsEnabled);
            return true;
        }
        catch (IllegalStateException | IllegalArgumentException ex) {
            return false;
        }
    }

    /**
     * Formats the 'lives-remaining' message, telling the player how many hits are left.
     * @param lives the lives currently left on the elevator.
     * @return the formatted message.
     */
    protected String livesRemainingMessage(int lives) {
        return this.livesRemainingMessage
            .replace("%lives", String.valueOf(lives))
            .replace("%max", String.valueOf(this.getMaxLives()));
    }

    /**
     * Formats the 'lives-cooldown' message, telling the player how long the elevator is out.
     * @param seconds the seconds the elevator is out of commission.
     * @return the formatted message.
     */
    protected String livesCooldownMessage(double seconds) {
        return this.livesCooldownMessage
            .replace("%seconds", String.valueOf((int) Math.ceil(seconds)));
    }

    /**
     * Gets the maximum amount of lives an elevator can have.
     * @return the maximum lives.
     */
    protected int getMaxLives() {
        return Math.max(1, this.livesAmount);
    }

    /**
     * Gets the key we store an elevator's life information under.
     * @param block the sign block.
     * @return the unique key for the sign block's location.
     */
    private String lifeKey(Block block) {
        return block.getWorld().getName() + "," + block.getX() + "," + block.getY() + "," + block.getZ();
    }

    private long getLifeRegenerationMillis() {
        return Math.max(1L, this.livesRegenerateSeconds) * 1000L;
    }

    private void cleanupExpiredElevatorLives(long now) {
        if (this.elevatorLives.isEmpty()) {
            return;
        }
        long lastCleanup = this.lastLifeCleanup.get();
        if (now - lastCleanup < 1000L || !this.lastLifeCleanup.compareAndSet(lastCleanup, now)) {
            return;
        }
        final int maxLives = this.getMaxLives();
        final long regenerationMillis = this.getLifeRegenerationMillis();
        for (String key : this.elevatorLives.keySet()) {
            this.elevatorLives.computeIfPresent(key, (ignored, life) -> {
                life.regenerate(now, maxLives, regenerationMillis);
                return life.lives >= maxLives ? null : life;
            });
        }
    }

    /**
     * Handles a hit on an elevator sign, taking one life off of it.
     * @param player the player that hit the sign.
     * @param block the sign that was hit.
     * @return true if this hit was counted, so the sign should not break normally.
     */
    protected boolean hitElevator(Player player, Block block) {
        if (!this.isElevatorSign(block)) {
            return false;
        }
        long now = System.currentTimeMillis();
        this.cleanupExpiredElevatorLives(now);
        final String key = this.lifeKey(block);
        final int maxLives = this.getMaxLives();
        final long regenerationMillis = this.getLifeRegenerationMillis();
        final HitResult result = new HitResult();
        this.elevatorLives.compute(key, (ignored, life) -> {
            if (life == null) {
                life = new ElevatorLife(maxLives);
            }
            life.regenerate(now, maxLives, regenerationMillis);
            if (life.blockedUntil > now) {
                result.onCooldown = true;
                result.cooldownSeconds = (life.blockedUntil - now) / 1000.0;
                return life;
            }
            --life.lives;
            life.lastHit = now;
            if (life.lives > 0) {
                result.livesRemaining = life.lives;
                return life;
            }
            if (!this.livesBreakOnEmpty) {
                life.blockedUntil = now + (this.livesCooldownSeconds * 1000L);
                result.onCooldown = true;
                result.cooldownSeconds = this.livesCooldownSeconds;
                return life;
            }
            result.broken = true;
            return null;
        });
        if (result.broken) {
            this.msg(player, this.livesBrokenMessage);
            this.breakElevator(block);
        }
        else if (result.onCooldown) {
            this.msg(player, this.livesCooldownMessage(result.cooldownSeconds));
        }
        else {
            this.msg(player, this.livesRemainingMessage(result.livesRemaining));
        }
        return true;
    }

    /**
     * Stops an elevator sign from being broken normally while it still has lives left.
     * @param player the player trying to break the sign, null if it wasn't a player.
     * @param block the sign being broken.
     * @return true if the break should be cancelled, false if it should go through.
     */
    protected boolean protectElevator(Player player, Block block) {
        if (!this.isElevatorSign(block)) {
            return false;
        }
        long now = System.currentTimeMillis();
        this.cleanupExpiredElevatorLives(now);
        final int maxLives = this.getMaxLives();
        final int[] lives = { maxLives };
        final long regenerationMillis = this.getLifeRegenerationMillis();
        this.elevatorLives.compute(this.lifeKey(block), (ignored, life) -> {
            if (life == null) {
                return null;
            }
            life.regenerate(now, maxLives, regenerationMillis);
            lives[0] = life.lives;
            return life.lives >= maxLives ? null : life;
        });
        //Out of lives, the sign is fair game to break.
        if (lives[0] <= 0) {
            return false;
        }
        if (player != null) {
            this.msg(player, this.livesRemainingMessage(lives[0]));
        }
        return true;
    }

    /**
     * Gets the seconds left on an elevator's cooldown.
     * @param block the sign to check.
     * @return the seconds left, or 0 if the elevator isn't on a cooldown.
     */
    protected double getElevatorCooldownLeft(Block block) {
        long now = System.currentTimeMillis();
        this.cleanupExpiredElevatorLives(now);
        final double[] cooldownLeft = { 0.0 };
        final int maxLives = this.getMaxLives();
        final long regenerationMillis = this.getLifeRegenerationMillis();
        this.elevatorLives.computeIfPresent(this.lifeKey(block), (ignored, life) -> {
            life.regenerate(now, maxLives, regenerationMillis);
            if (life.blockedUntil > now) {
                cooldownLeft[0] = (life.blockedUntil - now) / 1000.0;
                return life;
            }
            return life.lives >= maxLives ? null : life;
        });
        return cooldownLeft[0];
    }

    /**
     * Breaks the elevator sign and drops it on the ground.
     * @param block the sign to break.
     */
    private void breakElevator(Block block) {
        for (ItemStack drop : block.getDrops()) {
            block.getWorld().dropItemNaturally(block.getLocation().add(0.5, 0.5, 0.5), drop);
        }
        block.setType(Material.AIR);
    }


    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        //No permission to reload
        if (!sender.hasPermission(this.reloadPermission)) {
            sender.sendMessage(Color.c("&cYou don't have permission to use this!"));
            return true;
        }
        //Not using a valid command
        if (args.length == 0) {
            return false;
        }
        //Are they trying to reload?
        if (args[0].equalsIgnoreCase("reload")) {
            long timeNow = System.currentTimeMillis();
            this.configManager.reloadConfig();
            long timeThen = System.currentTimeMillis();
            sender.sendMessage(Color.c("&aReloaded the config in &e" + (timeThen - timeNow) + "ms &a!"));
            return true;
        }
        return false;
    }
    
    protected class SignInfo
    {
        private final int spaces;
        private final Direction direction;
        private final Location signLocation;
        
        public SignInfo(Sign sign, boolean floorsEnabled) {
            String line1 = sign.getLine(0);
            if (line1 == null || !line1.equals(Color.c(elevatorLineFormat))) {
                throw new IllegalStateException();
            }
            String line2 = sign.getLine(2);
            this.spaces = ((floorsEnabled && line2 != null && !line2.equals("")) ? Integer.parseInt(line2) : 1);
            this.direction = getDirectionFromString(sign.getLine(1));
            this.signLocation = sign.getLocation();
        }
        
        public Location getSignLocation() {
            return this.signLocation;
        }
        
        public Direction getDirection() {
            return this.direction;
        }
        
        public int getSpaces() {
            return this.spaces;
        }
    }

    protected final Direction getDirectionFromString(String str){
        if(str.equals(Color.c(elevatorUpFormat)))
            return Direction.UP;
        else if(str.equals(Color.c(elevatorDownFormat)))
            return Direction.DOWN;
        else
            throw new IllegalArgumentException();
    }
    
    protected enum Direction
    {
        UP, 
        DOWN;
    }

    /**
     * Holds the lives of a single elevator sign. This is only kept in memory, so every elevator
     * goes back to full lives when the server restarts.
     */
    protected static class ElevatorLife
    {
        int lives;
        long lastHit;
        long blockedUntil;

        ElevatorLife(int maxLives) {
            this.lives = maxLives;
        }

        void regenerate(long now, int maxLives, long regenerationMillis) {
            if (this.blockedUntil > 0L) {
                if (now >= this.blockedUntil) {
                    this.blockedUntil = 0L;
                    this.lives = maxLives;
                    this.lastHit = now;
                }
                return;
            }
            if (this.lives >= maxLives) {
                return;
            }
            long elapsed = now - this.lastHit;
            if (elapsed >= regenerationMillis) {
                int regenerated = (int)Math.min((long)(maxLives - this.lives), elapsed / regenerationMillis);
                this.lives += regenerated;
                this.lastHit += regenerated * regenerationMillis;
            }
        }
    }

    private static class HitResult
    {
        private int livesRemaining;
        private double cooldownSeconds;
        private boolean onCooldown;
        private boolean broken;
    }
}
 