package dev.jayse.everdeep.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.io.IOException;
import java.util.ArrayList;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class BreachGolemModelTest {
    @Test
    void everyFaceFitsTheTextureAndTheGolemFitsThePortal() throws IOException {
        var texture = BreachGolemModel.TEXTURE;
        var path = "/assets/" + texture.getNamespace() + "/" + texture.getPath();
        try (var stream = getClass().getResourceAsStream(path)) {
            assertNotNull(stream, path);
            var image = ImageIO.read(stream);
            assertNotNull(image);
            var root = BreachGolemModel.layer().bakeRoot();
            var vertices = new ArrayList<Float>();
            var buffer = mock(VertexConsumer.class);
            doAnswer(call -> {
                float x = call.getArgument(0);
                float y = call.getArgument(1);
                float z = call.getArgument(2);
                float u = call.getArgument(4);
                float v = call.getArgument(5);
                assertTrue(Math.abs(x) <= 0.7 && Math.abs(z) <= 0.7);
                assertTrue(y >= -0.5 && y <= 1.5);
                assertTrue(u >= 0 && u <= 1 && v >= 0 && v <= 1);
                assertEquals(Math.round(u * image.getWidth()), u * image.getWidth());
                assertEquals(Math.round(v * image.getHeight()), v * image.getHeight());
                vertices.add(y);
                return null;
            }).when(buffer).addVertex(anyFloat(), anyFloat(), anyFloat(), anyInt(), anyFloat(), anyFloat(),
                    anyInt(), anyInt(), anyFloat(), anyFloat(), anyFloat());
            root.render(new PoseStack(), buffer, 0, 0);
            assertTrue(vertices.contains(1.5F));
            assertTrue(vertices.stream().anyMatch(y -> y < 0));
        }
    }
}
