package uiux.lab;

import javafx.scene.SnapshotParameters;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.image.Image;
import javafx.scene.paint.Color;
import javafx.scene.paint.PhongMaterial;
import javafx.scene.shape.CullFace;
import javafx.scene.shape.MeshView;
import javafx.scene.shape.TriangleMesh;

import java.util.List;

public class DiceMeshFactory {

    public static MeshView createDice(double size, List<Image> faceTextures) {
        float h = (float) size / 2f;

        TriangleMesh mesh = new TriangleMesh();

        mesh.getPoints().addAll(
                // front
                -h, -h,  h,
                h, -h,  h,
                h,  h,  h,
                -h,  h,  h,

                // back
                h, -h, -h,
                -h, -h, -h,
                -h,  h, -h,
                h,  h, -h,

                // left
                -h, -h, -h,
                -h, -h,  h,
                -h,  h,  h,
                -h,  h, -h,

                // right
                h, -h,  h,
                h, -h, -h,
                h,  h, -h,
                h,  h,  h,

                // top
                -h, -h, -h,
                h, -h, -h,
                h, -h,  h,
                -h, -h,  h,

                // bottom
                -h,  h,  h,
                h,  h,  h,
                h,  h, -h,
                -h,  h, -h
        );

        float step = 1f / 6f;

        for (int i = 0; i < 6; i++) {
            float u0 = i * step;
            float u1 = (i + 1) * step;

            mesh.getTexCoords().addAll(
                    u0, 0,
                    u1, 0,
                    u1, 1,
                    u0, 1
            );
        }

        for (int face = 0; face < 6; face++) {
            int p = face * 4;
            int t = face * 4;

            mesh.getFaces().addAll(
                    p, t,     p + 1, t + 1, p + 2, t + 2,
                    p, t,     p + 2, t + 2, p + 3, t + 3
            );
        }

        Image atlas = createAtlas(faceTextures);

        PhongMaterial material = new PhongMaterial();
        material.setDiffuseMap(atlas);
        material.setSpecularColor(Color.WHITE);
        material.setSpecularPower(64);

        MeshView meshView = new MeshView(mesh);
        meshView.setMaterial(material);
        meshView.setCullFace(CullFace.BACK);

        return meshView;
    }

    private static Image createAtlas(List<Image> images) {
        int singleW = (int) images.get(0).getWidth();
        int singleH = (int) images.get(0).getHeight();

        Canvas canvas = new Canvas(singleW * 6.0, singleH);
        GraphicsContext g = canvas.getGraphicsContext2D();

        for (int i = 0; i < 6; i++) {
            g.drawImage(images.get(i), i * singleW, 0);
        }

        SnapshotParameters params = new SnapshotParameters();
        params.setFill(Color.TRANSPARENT);
        return canvas.snapshot(params, null);
    }
}