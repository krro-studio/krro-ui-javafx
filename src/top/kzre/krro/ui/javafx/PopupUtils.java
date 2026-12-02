package top.kzre.krro.ui.javafx;

import javafx.geometry.Point2D;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.stage.Popup;
import javafx.stage.Window;
import top.kzre.fxpopupmanager.PopupManager;
import top.kzre.fxpopupmanager.impl.PositionInsets;
import top.kzre.fxpopupmanager.impl.ToastArea;

public final class PopupUtils {
    private PopupUtils(){}
    public static ToastArea createBottomRightToastArea(PopupManager manager){
        return ToastArea.builder(manager)
                .insets(new PositionInsets(Pos.BOTTOM_RIGHT, 24, 48))
                .direction(ToastArea.Direction.UP)          // 贴底就往上长
                .contentCountLimit(3)
                .queueLimit(50)
                .overflow(ToastArea.OverflowPolicy.EVICT_OLDEST)
                .build();
    }

    public static ToastArea createBottomToastArea(PopupManager manager){
        return ToastArea.builder(manager)
                .insets(new PositionInsets(Pos.BOTTOM_RIGHT, 24, 48))
                .direction(ToastArea.Direction.UP)          // 贴底就往上长
                .contentCountLimit(3)
                .queueLimit(50)
                .overflow(ToastArea.OverflowPolicy.EVICT_OLDEST)
                .build();
    }

    public static Point2D windowCenter(Window window){
        return new Point2D(window.getWidth()/2,window.getHeight()/2);
    }


    public static Popup asFxPopup(Node  node){
        Popup popup = new Popup();
        popup.getContent().add(node);
        return popup;
    }

}
