// Android port of Spooner Systems (by CitizenSpooner): runs in front of his page's own scripts.
// His page files are not changed; this only adapts how a phone's browser hosts them.

// 1) Real pixel ratio. The app zooms the page out to fit a phone screen, but the WebView keeps reporting the
//    phone's full devicePixelRatio. Spooner sizes his 3D views by devicePixelRatio, so report the real one
//    (phone pixels per page pixel); his 3D views then come out 1:1 with the screen, like on a PC.
(function () {
  var r = Number(window.__spoonerTrueDpr || 0);
  if (r > 0) {
    try { Object.defineProperty(window, "devicePixelRatio", { get: function () { return r; }, configurable: true }); } catch (e) { }
  }
})();

// 2) The Windows app's WebView2 bridge. The page talks to its host with window.chrome.webview.postMessage(...)
//    and listens for "message" events; here those go to the Android app (AndroidHost) instead.
(function () {
  if (window.chrome && window.chrome.webview) return;
  var listeners = [];
  window.chrome = window.chrome || {};
  window.chrome.webview = {
    postMessage: function (m) {
      try { AndroidHost.post(typeof m === "string" ? m : JSON.stringify(m)); } catch (e) { console.log("bridge: " + e); }
    },
    addEventListener: function (type, fn) { if (type === "message" && listeners.indexOf(fn) < 0) listeners.push(fn); },
    removeEventListener: function (type, fn) { var i = listeners.indexOf(fn); if (i >= 0) listeners.splice(i, 1); }
  };
  // Android -> page (like WebView2's PostWebMessageAsString: event.data is the string)
  window.__spoonerHostDeliver = function (s) {
    var ev = { data: s };
    listeners.slice().forEach(function (fn) { try { fn(ev); } catch (e) { console.log("bridge listener: " + e); } });
  };
})();

// 3) 3D flicker fix. On some phones (found on a Galaxy Z Fold 4) the hologram flickers while it redraws often
//    (live telemetry, ~60 fps): with anti-aliasing on, the graphics driver sometimes shows an older frame.
//    Spooner's own frames are smooth and in order (measured), and turning anti-aliasing off for his 3D views
//    stops it. window.__spoonerAA is set by the app (gear menu > 3D anti-aliasing); default "off".
(function () {
  if (String(window.__spoonerAA || "off") !== "off") return;
  var orig = HTMLCanvasElement.prototype.getContext;
  HTMLCanvasElement.prototype.getContext = function (type, attrs) {
    if (/webgl/.test(String(type))) {
      var a = {};
      if (attrs) for (var k in attrs) a[k] = attrs[k];
      a.antialias = false;
      return orig.call(this, type, a);
    }
    return orig.apply(this, arguments);
  };
})();
