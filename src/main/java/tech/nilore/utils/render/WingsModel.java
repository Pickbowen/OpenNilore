package tech.nilore.utils.render;

import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;

public class WingsModel extends EntityModel<AvatarRenderState> {
   public final ModelPart wing = this.root.getChild("wing");
   public final ModelPart wingTip = this.wing.getChild("wingtip");

   @Override
   public void setupAnim(AvatarRenderState renderState) {
   }

   public WingsModel() {
      super(getTexturedModelData().bakeRoot());
   }

   public void setProgress(float f) {
      this.wing.xRot = (float)Math.toRadians(-80.0) - (float)Math.cos(f) * 0.2F;
      this.wing.yRot = (float)Math.toRadians(20.0) + (float)Math.sin(f) * 0.4F;
      this.wing.zRot = (float)Math.toRadians(20.0);
      this.wingTip.zRot = -((float)(Math.sin(f + 2.0F) + 0.5)) * 0.75F;
   }

   public static LayerDefinition getTexturedModelData() {
      MeshDefinition modelData = new MeshDefinition();
      PartDefinition root = modelData.getRoot();
      PartDefinition modelPartData = root.addOrReplaceChild(
         "wing",
         CubeListBuilder.create().texOffs(0, 0).addBox(-10.0F, -1.0F, -1.0F, 10.0F, 2.0F, 2.0F).texOffs(-10, 8).addBox(-10.0F, 0.0F, 0.5F, 10.0F, 0.0F, 10.0F),
         PartPose.offset(-2.0F, 0.0F, 0.0F)
      );
      modelPartData.addOrReplaceChild(
         "wingtip",
         CubeListBuilder.create().texOffs(0, 5).addBox(-10.0F, -0.5F, -0.5F, 10.0F, 1.0F, 1.0F).texOffs(-10, 18).addBox(-10.0F, 0.0F, 0.5F, 10.0F, 0.0F, 10.0F),
         PartPose.offset(-10.0F, 0.0F, 0.0F)
      );
      return LayerDefinition.create(modelData, 30, 30);
   }
}
