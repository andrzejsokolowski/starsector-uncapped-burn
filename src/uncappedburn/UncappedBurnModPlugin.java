package uncappedburn;

import com.fs.starfarer.api.BaseModPlugin;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.SectorAPI;

public class UncappedBurnModPlugin extends BaseModPlugin {

    @Override
    public void onApplicationLoad() {
        Settings.load();
    }

    @Override
    public void onGameLoad(boolean newGame) {
        Settings.load();
        SectorAPI sector = Global.getSector();
        // Transient: nothing of this mod is ever written into a save.
        sector.addTransientScript(new BurnUncapper());
        sector.getListenerManager().addListener(new BurnBarOverlay(), true);
    }

    @Override
    public void beforeGameSave() {
        // The speed and fuel changes live on game objects that are saved; take them off first.
        BurnUncapper.takeOffEverything();
    }
}
