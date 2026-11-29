package top.kzre.krro.ui.javafx;

import javafx.geometry.Bounds;
import javafx.scene.Node;
import javafx.scene.layout.Region;
import top.kzre.krro.ui.core.spec.IElement;

public class JavaFxElement implements IElement {
    private final Object id;
    private final Object key;
    private final Node node;

    public JavaFxElement(Object id, Object key, Node node) {
        this.id = id;
        this.key = key;
        this.node = node;
    }

    @Override
    public Object getId() {
        return id;
    }

    @Override
    public Object getKey() {
        return key;
    }

    @Override
    public double getWidth() {
        if (node instanceof Region region) {
            return region.getWidth();
        }
        // 非region 无有效数据，返回 NaN
        return Double.NaN;
    }

    @Override
    public double getHeight() {
        if (node instanceof Region region) {
            return region.getHeight();
        }
        return Double.NaN;
    }

    @Override
    public double getX() {
        return node.localToScene(0, 0).getX();
    }

    @Override
    public double getY() {
        return node.localToScene(0, 0).getY();
    }

    @Override
    public Object nativeObject() {
        return node;
    }
}
