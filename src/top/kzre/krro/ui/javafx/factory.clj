(ns top.kzre.krro.ui.javafx.factory
  "JavaFX 平台实现：元素工厂与节点渲染器。适配层，调用 tags 创建节点，处理通用属性。
   多方法根据容器类型的全限定名字符串进行分派，避免编译期加载 JavaFX 类。"
  (:require
   [clojure.java.io :as io]
   [clojure.string :as str]
   [taoensso.timbre :as log]
   [top.kzre.krro.core.context :as context]
   [top.kzre.krro.ui.core.bind :as bind]
   [top.kzre.krro.ui.core.protocol :as proto]
   [top.kzre.krro.ui.core.spec.element :as element]
   [top.kzre.krro.ui.core.spec.stylesheet :as stylesheet]
   [top.kzre.krro.ui.javafx.style :as style]
   [top.kzre.krro.ui.javafx.stylesheet :as javafx.stylesheet]
   [top.kzre.krro.ui.javafx.tags :as tags]
   [top.kzre.krro.ui.javafx.util :as javafx.util])
  (:import
    (java.io File)
    (java.net URI)
    (java.util Collection)
    (javafx.scene Node Parent)
    (javafx.scene.control
    Button
    CheckBox
    ComboBox
    Hyperlink
    Label
    MenuItem
    ProgressBar
    RadioButton
    Slider
    TextArea
    TextField)
    (javafx.scene.image ImageView)
    (javafx.scene.layout HBox StackPane VBox)
    (top.kzre.jdom.fx ElementBox FxElement)
    (top.kzre.krro.ui.javafx JavaFxElement JavaFXUtils)))

(defonce ^:private stylesheet-cache
         ;; canonical-uri -> {:mtime long-or-nil, :url string}
         (atom {}))

(defn clear-stylesheet-cache!
  "清空编译缓存。开发期改了 EDN 后调用。"
  []
  (reset! stylesheet-cache {}))

(defn- uri-mtime
  "file: URI 返回 lastModified；classpath 等返回 nil（永不失效）。"
  [^URI uri]
  (when (and uri (= "file" (.getScheme uri)))
    (let [f (io/file uri)]
      (when (.exists f) (.lastModified f)))))


(defn- write-temp-css
  "把 CSS 写入临时文件，返回可给 JavaFX 用的 URL 字符串。"
  ^String [^String css]
  (let [f (doto (File/createTempFile "krro-style-" ".css")
            (.deleteOnExit)
            (spit css))]
    (str (.toURI f))))

(defn- cached-stylesheet-url
  "返回该 EDN 编译后的 CSS 临时文件 URL（按 canonical URI 缓存）。"
  ^String [^URI base-uri]
  (let [mtime (uri-mtime base-uri)
        hit   (get @stylesheet-cache base-uri)]
    (if (and hit (or (nil? mtime) (= mtime (:mtime hit))))
      (:url hit)
      (let [edn          (stylesheet/load-stylesheet-edn base-uri)
            [expanded _] (stylesheet/expand-imports
                           edn {:base-uri    base-uri
                                :in-progress #{base-uri}})
            css          (javafx.stylesheet/compile-stylesheet expanded)
            url          (write-temp-css css)]
        (swap! stylesheet-cache assoc base-uri {:mtime mtime :url url})
        url))))


;; ── 样式表 ──────────────────────────────────────────

(defn- edn-stylesheet?
  "判断 location 是否是待编译的 EDN 样式表。
   支持字符串与 java.net.URI；只看路径部分后缀，忽略 scheme。"
  [location]
  (let [path (cond
               (instance? URI location) (.getPath ^URI location)
               (string? location)       location
               :else                    nil)]
    (and (string? path) (str/ends-with? path ".edn"))))

(defn- apply-stylesheets! [^Parent element new-styles]
  (let [styles (.getStylesheets element)]
    (.clear styles)
    (when new-styles
      (doseq [s (if (sequential? new-styles) new-styles [new-styles])]
        (try
          (if (edn-stylesheet? s)
            (.add styles (cached-stylesheet-url (stylesheet/->uri (str s))))
            (.add styles (str s)))
          (catch Exception e
            (log/error e "Failed to load stylesheet" s)))))))

(defn- unwrap-node [node]
  (cond
    (instance? Node node) node
    (instance? FxElement node) (.getNode ^FxElement node)
    :else node))

(defn- set-style! [^Node node style-map]
  (let [dom-node? (instance? ElementBox node)
        {:keys [css props]}
        (style/process-styles style-map
                              {:dom-node? dom-node?})
        properties (.getProperties node)]
    (.setStyle node css)
    (doseq [[k v] props]
      (.put properties k v))))

(defn- set-class [^Node node class-val]
  (when class-val
    (let [classes (if (vector? class-val) class-val [class-val])]
      (.addAll ^Collection (.getStyleClass node) (map name classes)))))

(defn diff-attrs! [element old-props new-props]
  (when (not= (:style old-props) (:style new-props))
    (if-let [style (:style new-props)]
      (set-style! element style)
      (.setStyle element "")))
  ;; 类
  (when (not= (:class old-props) (:class new-props))
    (.clear (.getStyleClass element))
    (set-class element (:class new-props)))

  (let [grow (:grow new-props)]
    (when (not= grow (:grow old-props))
      (javafx.util/set-grow element grow)))

  ;; 样式表：仅对 Parent 类型节点生效
  (when (not= (:stylesheet old-props) (:stylesheet new-props))
    (if (instance? Parent element)
      (apply-stylesheets! element (:stylesheet new-props))
      (log/warn
        "should not mark stylesheet on a node not Parent."
        {:element   element
         :old-props old-props
         :new-props new-props})))

  ;; 可见性和禁用
  (when (not= (:visible old-props) (:visible new-props))
    (.setVisible element (boolean (:visible new-props))))
  (when (not= (:disabled old-props) (:disabled new-props))
    (.setDisable element (boolean (:disabled new-props))))

  ;; 组件特定,
  (cond
    ;;alignment-self 后面再说
    (instance? VBox element)
    (let [new-alignment (:alignment new-props :top-left)]
      (when (not= (:alignment old-props) new-alignment)
        (.setAlignment ^VBox element (javafx.util/kw->pos new-alignment))))

    (instance? HBox element)
    (let [new-alignment (:alignment new-props :top-left)]
      (when (not= (:alignment old-props) new-alignment)
        (.setAlignment ^HBox element (javafx.util/kw->pos new-alignment))))

    (instance? StackPane element)
    (let [new-alignment (:alignment new-props :top-left)]
      (when (not= (:alignment old-props) new-alignment)
        (.setAlignment ^StackPane element (javafx.util/kw->pos new-alignment))))

    (instance? Label element)
    (when (not= (:content old-props) (:content new-props))
      (.setText ^Label element (or (:content new-props) "")))

    (instance? Button element)
    (when (not= (:content old-props) (:content new-props))
      (.setText ^Button element (or (:content new-props) "")))

    (instance? CheckBox element)
    (do
      (when (not= (:content old-props) (:content new-props))
        (.setText ^CheckBox element (or (:content new-props) "")))
      (when (not= (:checked old-props) (:checked new-props))
        (.setSelected ^CheckBox element (boolean (:checked new-props)))))

    (instance? RadioButton element)
    (do
      (when (not= (:content old-props) (:content new-props))
        (.setText ^RadioButton element (or (:content new-props) "")))
      (when (not= (:checked old-props) (:checked new-props))
        (.setSelected ^RadioButton element (boolean (:checked new-props)))))

    (instance? TextField element)
    (when (not= (:content old-props) (:content new-props))
      (.setText ^TextField element (or (:content new-props) "")))

    (instance? TextArea element)
    (when (not= (:content old-props) (:content new-props))
      (.setText ^TextArea element (or (:content new-props) "")))

    (instance? ComboBox element)
    (do
      (when (not= (:items old-props) (:items new-props))
        (let [^ComboBox cb element
              ^Collection cur-items (.getItems cb)]
          (.clear cur-items)
          (when-let [items (:items new-props)]
            (.addAll cur-items items))))
      (when (not= (:value old-props) (:value new-props))
        (.setValue ^ComboBox element (:value new-props))))

    (instance? Slider element)
    (when (not= (:value old-props) (:value new-props))
      (.setValue ^Slider element (double (:value new-props))))

    (instance? ProgressBar element)
    (when (not= (:value old-props) (:value new-props))
      (.setProgress ^ProgressBar element (double (:value new-props))))

    (instance? ImageView element)
    (when (not= (:src old-props) (:src new-props))
      (JavaFXUtils/imageViewSetSrc ^ImageView element (:src new-props)))

    (instance? Hyperlink element)
    (when (not= (:content old-props) (:content new-props))
      (.setText ^Hyperlink element (or (:content new-props) "")))

    (instance? MenuItem element)
    (when (not= (:content old-props) (:content new-props))
      (.setText ^MenuItem element (or (:content new-props) "")))))



(defn- reg-bindings
  "注册项目绑定与 Frame 绑定。"
  [^Node node bind bindf context]
  (when bind
    (let [{:keys [path apply-fn getter bind-ctx]} bind
          ctx (or bind-ctx bind/*default-bind-manager*)]
      (bind/register! ctx node apply-fn :path path :getter getter)))
  (when bindf
    (let [{:keys [path apply-fn getter]} bindf
          ctx (bind/context-ensure! context)]
      (bind/register! ctx node apply-fn :path path :getter getter))))

(defn- setup-hooks!
  "安装 vnode 生命週期钩子。"
  [vnode hooks]
  (when hooks
    (doseq [[k f] hooks]
      (proto/set-hook! vnode k f))))

(def ^:private element-registry-key ::element-registry)

(defn- find-element
  [context ref]
  (when-let [registry (context/param context element-registry-key)]
    (get registry ref)))

(alter-var-root #'element/*ref* (constantly find-element))

(defn- vnode-ref [vnode]
  (:ref (proto/node-props vnode)))

(defn- reg-ref!
  [context vnode fx-node]
  (when (instance? Node fx-node)
    (when-let [ref (vnode-ref vnode)]
      (let [el (JavaFxElement. (proto/node-id vnode)
                               (proto/node-key vnode)
                               fx-node)
            registry (context/ensure-param! context element-registry-key {})
            registry' (assoc registry ref el)]
        (context/set-param! context element-registry-key registry')))))

(defn unreg-ref!
  [context {:keys [ref]}]
  (when ref
    (when-let [registry (context/param context element-registry-key)]
      (let [registry' (dissoc registry ref)]
        (context/set-param! context element-registry-key registry')))))

(defn diff-ref! [context old-vnode new-node fx-node]
  (let [old-ref (vnode-ref old-vnode)
        new-ref (vnode-ref new-node)]
    (when-not (= old-ref new-ref)
      (when old-ref
        (unreg-ref! context old-ref))
      (when new-ref
        (reg-ref! context new-node fx-node)))))

(defn- create-node [vnode context]
  (let [tag    (proto/node-type vnode)
        props  (proto/node-props vnode)
        result (tags/create-element tag props context)]
    (if (map? result)
      (let [{:keys [node hooks binding context-binding]} result
            node' (unwrap-node node)]
        ;; 1. 应用静态属性（样式、拖拽、样式表等）
        (diff-attrs! node' {} props)
        ;; 2. 注册钩子
        (setup-hooks! vnode hooks)
        ;; 3. 注册绑定
        (reg-bindings node' binding context-binding context)
        node)
      ;; 传统返回值（仅节点）
      (let [^Node node result]
        (diff-attrs! (unwrap-node node) {} props)
        node))))

;; ── 元素工厂 ────────────────────────────────────────
(defrecord JavaFxElementFactory []
  proto/IElementFactory
  (create-element [_ vnode context]
    ;; context 可能是任意的 frame 或者是 window
    (let [node (create-node vnode context)]
      (reg-ref! context vnode (unwrap-node node))
      node))
  (update-properties [_ element old-vnode new-vnode context]
    (let [fx-node (unwrap-node element)]
      (diff-ref! context old-vnode new-vnode fx-node)
      (if (-> new-vnode proto/node-hooks :on-update)
        element
        (let [old-props (proto/node-props old-vnode)
              new-props (proto/node-props new-vnode)]
          (diff-attrs! fx-node old-props new-props)))))
  (destroy-element [_ vnode context]
    ;; 注销元素id定位
    (unreg-ref! context (proto/node-props vnode))
    ;; 注销双向绑定
    (when-let [element (proto/node-element vnode)]
      (bind/unregister! element)
      (when-let [ctx (bind/context-get context)]
        (bind/unregister! ctx element))
      (when-let [ctx (:bind-ctx (proto/node-props vnode))]
        (bind/unregister! ctx element)))))

(def ^:private factory* (->JavaFxElementFactory))

(defn factory [] factory*)