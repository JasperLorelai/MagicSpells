package com.nisovin.magicspells.spells.instant;

import java.util.Iterator;
import java.util.Collection;

import com.google.common.collect.Multimap;
import com.google.common.collect.ArrayListMultimap;

import org.bukkit.util.Vector;
import org.bukkit.entity.Player;
import org.bukkit.event.Listener;
import org.bukkit.event.EventHandler;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.EventPriority;

import io.papermc.paper.event.entity.EntityLandEvent;

import com.nisovin.magicspells.util.*;
import com.nisovin.magicspells.Subspell;
import com.nisovin.magicspells.MagicSpells;
import com.nisovin.magicspells.spells.InstantSpell;
import com.nisovin.magicspells.util.config.ConfigData;
import com.nisovin.magicspells.spelleffects.EffectPosition;

public class LeapSpell extends InstantSpell {

	private static LeapMonitor leapMonitor;

	private final String landSpellName;

	private final ConfigData<Float> rotation;
	private final ConfigData<Float> upwardVelocity;
	private final ConfigData<Float> forwardVelocity;

	private final ConfigData<Boolean> clientOnly;
	private final ConfigData<Boolean> cancelDamage;
	private final ConfigData<Boolean> addVelocityInstead;
	private final ConfigData<Boolean> powerAffectsVelocity;

	private Subspell landSpell;

	public LeapSpell(MagicConfig config, String spellName) {
		super(config, spellName);

		rotation = getConfigDataFloat("rotation", 0F);
		upwardVelocity = getConfigDataFloat("upward-velocity", 15F);
		forwardVelocity = getConfigDataFloat("forward-velocity", 40F);

		clientOnly = getConfigDataBoolean("client-only", false);
		cancelDamage = getConfigDataBoolean("cancel-damage", true);
		addVelocityInstead = getConfigDataBoolean("add-velocity-instead", false);
		powerAffectsVelocity = getConfigDataBoolean("power-affects-velocity", true);

		landSpellName = getConfigString("land-spell", "");
	}

	@Override
	public void initialize() {
		super.initialize();

		landSpell = initSubspell(landSpellName,
				"LeapSpell '" + internalName + "' has an invalid land-spell defined!",
				true);

		if (leapMonitor == null) {
			leapMonitor = new LeapMonitor();
			registerEvents(leapMonitor);
		}
	}

	protected void turnOff() {
		if (leapMonitor != null) {
			unregisterEvents(leapMonitor);
			leapMonitor = null;
		}
	}

	@Override
	public CastResult cast(SpellData data) {
		Vector v = data.caster().getLocation().getDirection();

		float forwardVelocity = this.forwardVelocity.get(data) / 10;
		if (powerAffectsVelocity.get(data)) forwardVelocity *= data.power();

		float upwardVelocity = this.upwardVelocity.get(data) / 10;
		if (powerAffectsVelocity.get(data)) upwardVelocity *= data.power();

		v.setY(0).normalize().multiply(forwardVelocity).setY(upwardVelocity);

		float rotation = this.rotation.get(data);
		if (rotation != 0) Util.rotateVector(v, rotation);

		if (addVelocityInstead.get(data)) v = data.caster().getVelocity().add(v);
		if (data.caster().isOnGround()) v.setY(Math.max(v.getY(), 0.01));

		v = Util.makeFinite(v);

		if (clientOnly.get(data) && data.caster() instanceof Player caster) {
			MagicSpells.getVolatileCodeHandler().setClientVelocity(caster, v);
		} else data.caster().setVelocity(v);

		leapMonitor.add(new LeapData(this, data, cancelDamage.get(data)));

		playSpellEffects(EffectPosition.CASTER, data.caster(), data);
		return new CastResult(PostCastAction.HANDLE_NORMALLY, data);
	}

	public static Multimap<LivingEntity, LeapData> getJumping() {
		return leapMonitor.jumping;
	}

	public boolean isJumping(LivingEntity livingEntity) {
		Collection<LeapData> data = leapMonitor.jumping.get(livingEntity);
		if (data.isEmpty()) return false;

		for (LeapData leapData : data)
			if (leapData.leapSpell == this)
				return true;

		return false;
	}

	public Subspell getLandSpell() {
		return landSpell;
	}

	public void setLandSpell(Subspell landSpell) {
		this.landSpell = landSpell;
	}

	private static class LeapMonitor implements Listener {

		private final Multimap<LivingEntity, LeapData> jumping = ArrayListMultimap.create();

		public void add(LeapData data) {
			jumping.put(data.spellData().caster(), data);
		}

		@EventHandler(priority = EventPriority.LOWEST)
		public void onLand(EntityLandEvent event) {
			if (!(event.getEntity() instanceof LivingEntity caster) || !caster.isOnGround()) return;

			Iterator<LeapData> it = jumping.get(caster).iterator();
			while (it.hasNext()) {
				LeapData data = it.next();
				if (data.cancelDamage) {
					event.setCancelled(true);
				}

				if (data.leapSpell.landSpell != null) data.leapSpell.landSpell.subcast(data.spellData);
				data.leapSpell.playSpellEffects(EffectPosition.TARGET, caster.getLocation(), data.spellData);

				it.remove();
			}
		}

	}

	public record LeapData(LeapSpell leapSpell, SpellData spellData, boolean cancelDamage) {
	}

}
