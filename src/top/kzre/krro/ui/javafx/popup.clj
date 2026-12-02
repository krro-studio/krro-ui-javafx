(ns top.kzre.krro.ui.javafx.popup
  (:require
   [taoensso.timbre :as log]
   [top.kzre.krro.ui.core.diff :as diff]
   [top.kzre.krro.ui.core.spec.popup :as popup]
   [top.kzre.krro.ui.core.vnode :as vnode]
   [top.kzre.krro.ui.javafx.factory :as factory]
   [top.kzre.krro.ui.javafx.patcher :as patcher]
   [top.kzre.krro.ui.javafx.window :as javafx.window])
  (:import
   [javafx.geometry Point2D]
   (javafx.scene Node)
   (javafx.scene.layout StackPane)
   (javafx.stage Window )
   (top.kzre.fxpopupmanager
    DefaultPopupManager
    DismissPolicy
    OutsideClickAction
    ParentClickAction
    PopupLayer
    PopupManager
    PopupShowRequest)
   (top.kzre.fxpopupmanager.impl
    Popup
    ToastArea
    ToastSpec
    ToastSpec$Builder
    ToastSpec$Severity)
   (top.kzre.krro.ui.javafx PopupAnchor PopupUtils)))

(defn- kw->severity [kw]
  (case kw
    :info
    ToastSpec$Severity/INFO
    :warning
    ToastSpec$Severity/WARNING
    :error
    ToastSpec$Severity/ERROR
    :success
    ToastSpec$Severity/SUCCESS
    (do
      (log/warn "unknown severity keyword" )
      ToastSpec$Severity/INFO)))

(defn- resolve-toast-action
  [^ToastSpec$Builder builder
   {:keys [action-label
           action
           dismiss-on-action?]
    :or {action-label "Make"}}]
  (if action
    (cond-> builder
            action (.action
                     action-label
                     (reify Runnable
                       (run [_]
                         (action))))
            (some? dismiss-on-action?)
            (.closeOnAction (boolean dismiss-on-action?)))
    builder))

(defn- show-toast
  [{:keys [bottom-right-toasts
           bottom-toasts
          ]}
   {:keys [position
           title
           message
           severity
           dismissable?]
    :or {message "Hello Krro!"
         dismissable? true
         severity :info}
    :as params}]
  (let [toasts
        (if (= position :bottom)
          bottom-toasts
          bottom-right-toasts)]
    (.show toasts
           (-> (ToastSpec/message message)
               (.title title)
               (.severity (kw->severity severity))
               (.dismissible (boolean dismissable?))
               (resolve-toast-action params)
               (.build)))))

(defn- render-vnode
  [{:keys [factory patcher window]}
   {:keys [layout]}]
  (let [new-vnode (vnode/edn->vnode layout)
        element-root (StackPane.)]
    (diff/diff!
      factory patcher window
      element-root nil new-vnode)
    element-root))

(defn- kw->layer [kw]
  (case kw
    :mask PopupLayer/MASK
    :panel PopupLayer/PANEL
    :popover PopupLayer/POPOVER
    :modal PopupLayer/MODAL
    :toast PopupLayer/TOAST
    ))

(defn- resolve-layer [layer]
  (cond
    (number? layer)
    ;; TODO 开放构造
    PopupLayer/POPUP_PANEL
    (keyword? layer)
    (kw->layer layer)
    :else
    (do
      (log/warn "unknown layer value" layer)
      PopupLayer/POPUP_PANEL)))

(defn- fx-window-center [^Window window]
  (let [^Point2D pt (PopupUtils/windowCenter window)]
    {:x (.getX pt)
     :y (.getY pt)}))

(defn resolve-anchor
  [^Window window
   {:keys [x y]}]
  (let [{:keys [x y]}
        (if (and x y)
          {:x x :y y}
          (fx-window-center window))]
    (PopupAnchor.
      x y Double/NaN Double/NaN)))



(defn show-node
  [^Node node
   {:keys [window
           manager]}
   {:keys [layer]
    :or {layer :panel}
    :as params}]
  (let [stage (javafx.window/window-stage window)
        popup-layer (resolve-layer layer)
        ^PopupAnchor anchor (resolve-anchor stage params)
        request
        (-> (PopupShowRequest/builder)
            (.popup (Popup. (PopupUtils/asFxPopup node)))
            (.layer popup-layer)
            (.anchor nil)  ; 已解析成屏幕坐标，不靠锚点
            (.anchorX (.-x anchor))
            (.anchorY (.-y anchor))
            (.outsideClickAction OutsideClickAction/CLOSE_ALL)
            (.parentClickAction ParentClickAction/NONE)
            (.dismissPolicy DismissPolicy/AUTO)
            (.build))]
    (.show ^PopupManager manager request)))

(defn- show-vnode
  "显示用 vnode 渲染的节点"
  [mgr
   params]
  (let [^Node content (render-vnode mgr params)]
    (show-node content mgr params)))

(defn- show-popup
  [mgr
   {:keys [type] :as params}]
  (case type
    :toast
    (show-toast mgr params)
    :layout
    (show-vnode mgr params)
    (do
      (log/error "invalid popup type")
      nil)))

(defrecord JavafxPopupManager
  [^DefaultPopupManager manager
   ^ToastArea bottom-right-toasts
   ^ToastArea bottom-toasts
   factory                                                  ;; 元素工厂
   patcher                                                  ;; 元素层级关系修改器
   window]
  popup/IPopupManager
  (open [this params]
    (show-popup this params))
  (close [_ handle params] "关闭popup")
  (close-all [_ params] "关闭所有popup")
  (open? [_ handle params] "查询窗口打开状态"))


(defn- create-manager [win]
  (let [stage (javafx.window/window-stage win)
        manager (-> (DefaultPopupManager/builder)
                    (.owner stage)
                    (.build))]
    manager))


;; TODO 利用 diff 渲染上下文 或者兼容的上下文选项

(defn- factory
  "管理器工厂"
  [win]
  (let [mgr (create-manager win)
        bottom-right-toasts (PopupUtils/createBottomRightToastArea mgr)
        bottom-toasts (PopupUtils/createBottomToastArea mgr)]
    (->JavafxPopupManager
      mgr
      bottom-right-toasts bottom-toasts
      (factory/factory)
      (patcher/patcher)
      win)))

(defn install! []
  (popup/install! factory))