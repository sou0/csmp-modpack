package br.csmp.core.sculk;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;

/**
 * Desenha a estatua de quem saiu do jogo como se fosse ele: um jogador de mentira com o mesmo id passa pelo desenho
 * normal de jogador, e ai a pose travada e o sculk (que o jogo guarda pelo id) saem iguais aos de quando ele estava.
 */
public class EstatuaRenderer extends EntityRenderer<EstatuaEntity> {
    private final Map<Integer, RemotePlayer> falsos = new HashMap<>();

    public EstatuaRenderer(EntityRendererProvider.Context contexto) {
        super(contexto);
        this.shadowRadius = 0.5F;
    }

    @Override
    public void render(EstatuaEntity estatua, float yaw, float parcial, PoseStack pilha, MultiBufferSource buffers, int luz) {
        Minecraft mc = Minecraft.getInstance();
        UUID dono = estatua.dono();
        ClientLevel nivel = mc.level;
        if (dono == null || nivel == null) return;
        RemotePlayer falso = falsos.get(estatua.getId());
        if (falso == null || falso.level() != nivel || !dono.equals(falso.getUUID())) {
            if (falsos.size() > 64) falsos.clear();
            falso = criar(mc, nivel, estatua, dono);
            falsos.put(estatua.getId(), falso);
        }
        falso.setPos(estatua.getX(), estatua.getY(), estatua.getZ());
        falso.xo = falso.getX();
        falso.yo = falso.getY();
        falso.zo = falso.getZ();
        falso.setYRot(estatua.getYRot());
        falso.yRotO = estatua.getYRot();
        falso.yBodyRot = falso.yBodyRotO = estatua.getYRot();
        falso.yHeadRot = falso.yHeadRotO = estatua.getYRot() + estatua.giro();
        falso.setXRot(estatua.inclina());
        falso.xRotO = estatua.inclina();
        mc.getEntityRenderDispatcher().getRenderer(falso).render(falso, estatua.getYRot(), parcial, pilha, buffers, luz);
    }

    private static RemotePlayer criar(Minecraft mc, ClientLevel nivel, EstatuaEntity estatua, UUID dono) {
        GameProfile perfil = new GameProfile(dono, estatua.nome().isEmpty() ? "?" : estatua.nome());
        if (!estatua.textura().isEmpty()) {
            perfil.getProperties().put("textures", new Property("textures", estatua.textura()));
        }
        Supplier<PlayerSkin> pele = mc.getSkinManager().lookupInsecure(perfil);
        return new RemotePlayer(nivel, perfil) {
            @Override
            public PlayerSkin getSkin() {
                PlayerSkin s = pele.get();
                return s != null ? s : DefaultPlayerSkin.get(dono);
            }
        };
    }

    @Override
    public ResourceLocation getTextureLocation(EstatuaEntity estatua) {
        return DefaultPlayerSkin.getDefaultTexture();
    }
}
