/* global Cesium */
/**
 * Capitán Spatial Modes Extension for CesiumJS:
 * 1) Route Flythrough (progressive orange path, blue tracker, photo stacks, terrain elevation sampling)
 * 2) Tactical 3D Physical-Object Scenario (.glb models, geodetic grid, radar rings, crimson focal zone, A/B/C/D callouts)
 *
 * Strictly zero fake/hardcoded data: every coordinate, photo, model, and callout comes from Kotlin bridge payloads.
 */
(function () {
  'use strict';

  var MODEL_PATHS = {
    vessel_ship: './models/vessel_ship.glb',
    vessel_skiff: './models/vessel_skiff.glb',
    aircraft_jet: './models/aircraft_jet.glb',
    satellite_orbiter: './models/satellite_orbiter.glb',
    hazard_beacon: './models/hazard_beacon.glb'
  };

  var routeSource = null;
  var scenarioSource = null;
  var routeCfg = null;
  var scenarioCfg = null;
  var routeProgress = 0.0;
  var routeFollowCam = true;
  var lastSampledKey = '';
  var routeTrailCoords = [];
  var routeTrackerPos = null;
  var routeTrailEntity = null;
  var routeTrackerEntity = null;
  var lastCamTrackMs = 0;

  var routeOverlayEl = null;
  var scenarioOverlayEl = null;
  var scenarioSvgEl = null;
  var scenarioCardEls = [];
  var scenarioFocusEl = null;
  var routePhotoEls = [];
  var lastProjectionMs = 0;
  var hookedViewer = null;

  function ensureOverlays() {
    if (!routeOverlayEl) {
      routeOverlayEl = document.getElementById('routePhotoOverlay');
    }
    if (!scenarioOverlayEl) {
      scenarioOverlayEl = document.getElementById('scenarioCalloutOverlay');
    }
    if (!scenarioSvgEl && scenarioOverlayEl) {
      scenarioSvgEl = document.getElementById('scenarioLeaderSvg');
    }
  }

  function safeNum(v, fb) {
    var n = Number(v);
    return Number.isFinite(n) ? n : fb;
  }

  function clamp01(v) {
    return Math.max(0, Math.min(1, safeNum(v, 0)));
  }

  function escapeHtml(s) {
    return String(s || '')
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;');
  }

  function projectWorld(viewer, worldPos) {
    if (!viewer || !worldPos || typeof Cesium === 'undefined') return null;
    try {
      var occluder = new Cesium.EllipsoidalOccluder(Cesium.Ellipsoid.WGS84, viewer.camera.positionWC);
      if (!occluder.isPointVisible(worldPos)) return null;
      var fn = (Cesium.SceneTransforms && typeof Cesium.SceneTransforms.worldToWindowCoordinates === 'function')
        ? Cesium.SceneTransforms.worldToWindowCoordinates
        : (Cesium.SceneTransforms && Cesium.SceneTransforms.wgs84ToWindowCoordinates);
      if (!fn) return null;
      var win = fn(viewer.scene, worldPos);
      if (!Cesium.defined(win) || !Number.isFinite(win.x) || !Number.isFinite(win.y)) return null;
      return { x: win.x, y: win.y };
    } catch (e) {
      return null;
    }
  }

  function requestRender(viewer) {
    if (!viewer || !viewer.scene) return;
    try { viewer.scene.requestRender(); } catch (e) {}
  }

  function offsetLatLon(latDeg, lonDeg, eastM, northM) {
    var R = 6378137.0;
    var dLat = (northM / R) * (180.0 / Math.PI);
    var cosLat = Math.max(0.2, Math.cos(latDeg * Math.PI / 180.0));
    var dLon = (eastM / (R * cosLat)) * (180.0 / Math.PI);
    return { lat: latDeg + dLat, lon: lonDeg + dLon };
  }

  function buildCircleRing(latDeg, lonDeg, radiusM, segments, altM) {
    var flat = [];
    var n = segments || 48;
    for (var i = 0; i <= n; i++) {
      var a = (i / n) * Math.PI * 2.0;
      var pt = offsetLatLon(latDeg, lonDeg, Math.cos(a) * radiusM, Math.sin(a) * radiusM);
      flat.push(pt.lon, pt.lat);
      if (altM !== undefined) flat.push(altM);
    }
    return flat;
  }

  function notifyBridge(name, obj) {
    try {
      if (window.CapitainGlobeBridge && typeof window.CapitainGlobeBridge[name] === 'function') {
        window.CapitainGlobeBridge[name](JSON.stringify(obj));
      }
    } catch (e) {}
  }

  function applyScenarioAtmosphere(viewer, active) {
    if (!viewer || !viewer.scene) return;
    var container = document.getElementById('cesiumContainer');
    if (container) {
      if (active) {
        container.classList.add('scenario-grade');
      } else {
        container.classList.remove('scenario-grade');
      }
    }
    try {
      viewer.scene.fog.enabled = Boolean(active);
      if (active) {
        viewer.scene.fog.density = 0.00018;
      }
    } catch (e) {}
  }

  // ---------------------------------------------------------------------------
  // MODE 1: GPS ROUTE FLYTHROUGH (Komoot-inspired progressive 3D route)
  // ---------------------------------------------------------------------------
  function clearRoute(viewer) {
    routeCfg = null;
    routeTrailCoords = [];
    routeTrackerPos = null;
    routeTrailEntity = null;
    routeTrackerEntity = null;
    routePhotoEls = [];
    if (routeSource && viewer) {
      try { routeSource.entities.removeAll(); } catch (e) {}
    }
    ensureOverlays();
    if (routeOverlayEl) {
      routeOverlayEl.innerHTML = '';
      routeOverlayEl.classList.remove('visible');
    }
  }

  function interpolateRouteAt(t) {
    if (!routeCfg || !Array.isArray(routeCfg.waypoints) || routeCfg.waypoints.length < 2) return null;
    var wps = routeCfg.waypoints;
    var frac = clamp01(t);
    var totalDist = safeNum(routeCfg.totalDistanceKm, 0);
    if (totalDist <= 0.0001) {
      var idx = Math.min(wps.length - 1, Math.round(frac * (wps.length - 1)));
      return { wp: wps[idx], index: idx, partial: false };
    }
    var targetDist = frac * totalDist;
    for (var i = 0; i < wps.length - 1; i++) {
      var a = wps[i];
      var b = wps[i + 1];
      var da = safeNum(a.distKm, 0);
      var db = safeNum(b.distKm, 0);
      if (targetDist <= db || i === wps.length - 2) {
        var segLen = Math.max(0.00001, db - da);
        var u = clamp01((targetDist - da) / segLen);
        var dLon = safeNum(b.lon, 0) - safeNum(a.lon, 0);
        if (dLon > 180) dLon -= 360;
        if (dLon < -180) dLon += 360;
        var lon = safeNum(a.lon, 0) + dLon * u;
        if (lon > 180) lon -= 360;
        if (lon < -180) lon += 360;
        return {
          wp: {
            lat: safeNum(a.lat, 0) + (safeNum(b.lat, 0) - safeNum(a.lat, 0)) * u,
            lon: lon,
            elevM: safeNum(a.elevM, 0) + (safeNum(b.elevM, 0) - safeNum(a.elevM, 0)) * u,
            distKm: targetDist,
            headingDeg: safeNum(a.headingDeg, 0)
          },
          index: i,
          partial: true
        };
      }
    }
    return { wp: wps[wps.length - 1], index: wps.length - 1, partial: false };
  }

  function updateRouteGeometry(viewer, t, forceCamera) {
    if (!viewer || !routeCfg || !routeSource) return;
    var wps = routeCfg.waypoints;
    if (!Array.isArray(wps) || wps.length < 2) return;
    var interp = interpolateRouteAt(t);
    if (!interp) return;

    var coords = [];
    for (var i = 0; i <= interp.index; i++) {
      var w = wps[i];
      var alt = Math.max(12, safeNum(w.elevM, 0));
      // Keep ground routes tightly draped while high-altitude tracks stay airborne.
      var altUse = routeCfg.hasRealElevation && alt > 8000 ? alt : 14;
      coords.push(Cesium.Cartesian3.fromDegrees(safeNum(w.lon, 0), safeNum(w.lat, 0), altUse));
    }
    var cur = interp.wp;
    var curAlt = routeCfg.hasRealElevation && safeNum(cur.elevM, 0) > 8000 ? safeNum(cur.elevM, 0) : 14;
    var curPos = Cesium.Cartesian3.fromDegrees(safeNum(cur.lon, 0), safeNum(cur.lat, 0), curAlt);
    coords.push(curPos);

    routeTrailCoords = coords;
    routeTrackerPos = curPos;

    if (routeFollowCam && (forceCamera || (performance.now() - lastCamTrackMs) > 95)) {
      lastCamTrackMs = performance.now();
      var totalKm = Math.max(1.0, safeNum(routeCfg.totalDistanceKm, 10));
      var baseRange = Math.max(1600, Math.min(2800000, totalKm * 620));
      if (routeCfg.hasRealElevation && curAlt > 8000) {
        baseRange = Math.max(450000, Math.min(4800000, curAlt * 4.5));
      }
      var headingRad = Cesium.Math.toRadians(safeNum(cur.headingDeg, 0));
      var pitchRad = Cesium.Math.toRadians(t >= 0.995 ? -56 : -40);
      if (t >= 0.995) {
        baseRange *= 1.55;
      }
      try {
        viewer.camera.lookAt(
          curPos,
          new Cesium.HeadingPitchRange(headingRad, pitchRad, baseRange)
        );
        // Immediately unlock transform so user can pan/zoom whenever paused.
        viewer.camera.lookAtTransform(Cesium.Matrix4.IDENTITY);
      } catch (e) {}
    }

    updateRoutePhotos(viewer);
    requestRender(viewer);
  }

  function buildRoutePhotoDom() {
    ensureOverlays();
    routePhotoEls = [];
    if (!routeOverlayEl) return;
    routeOverlayEl.innerHTML = '';
    var stops = (routeCfg && Array.isArray(routeCfg.photoStops)) ? routeCfg.photoStops : [];
    if (stops.length === 0) {
      routeOverlayEl.classList.remove('visible');
      return;
    }
    routeOverlayEl.classList.add('visible');
    for (var i = 0; i < stops.length; i++) {
      var stop = stops[i];
      if (!stop || !stop.url || String(stop.url).indexOf('https://') !== 0) continue;
      var card = document.createElement('div');
      card.className = 'route-photo-card';
      var rot = (i % 2 === 0 ? -4.5 : 4.2);
      card.setAttribute('data-rot', String(rot));
      card.innerHTML =
        '<div class="route-photo-back back-a"></div>' +
        '<div class="route-photo-back back-b"></div>' +
        '<div class="route-photo-front">' +
        '<img src="' + escapeHtml(stop.url) + '" alt="' + escapeHtml(stop.caption) + '" referrerpolicy="no-referrer" crossorigin="anonymous" />' +
        '</div>' +
        '<div class="route-photo-tip"></div>';
      routeOverlayEl.appendChild(card);
      routePhotoEls.push({
        el: card,
        stop: stop,
        rot: rot
      });
    }
  }

  function updateRoutePhotos(viewer) {
    if (!viewer || !routeOverlayEl || routePhotoEls.length === 0 || !routeCfg) return;
    var w = window.innerWidth || 360;
    var h = window.innerHeight || 640;
    for (var i = 0; i < routePhotoEls.length; i++) {
      var item = routePhotoEls[i];
      var stop = item.stop;
      var delta = routeProgress - safeNum(stop.progress, 0);
      // Pop in smoothly right as the tracker arrives, stay visible while near, fade out after passing.
      var visibleWindow = delta >= -0.04 && delta <= 0.24;
      if (!visibleWindow) {
        item.el.style.opacity = '0';
        item.el.style.transform = 'translate3d(-999px,-999px,0) scale(0.7)';
        continue;
      }
      var worldPos = Cesium.Cartesian3.fromDegrees(safeNum(stop.lon, 0), safeNum(stop.lat, 0), 20);
      var pt = projectWorld(viewer, worldPos);
      if (!pt || pt.x < -20 || pt.x > w + 20 || pt.y < 36 || pt.y > h - 100) {
        item.el.style.opacity = '0';
        continue;
      }
      var pop = delta < 0.02 ? clamp01((delta + 0.04) / 0.06) : 1.0;
      var fadeOut = delta > 0.14 ? clamp01(1.0 - (delta - 0.14) / 0.10) : 1.0;
      var alpha = pop * fadeOut;
      var scale = 0.72 + 0.28 * pop;
      var tx = Math.max(46, Math.min(w - 46, pt.x));
      var ty = Math.max(108, Math.min(h - 170, pt.y - 10));
      item.el.style.opacity = alpha.toFixed(3);
      item.el.style.transform =
        'translate3d(' + tx.toFixed(1) + 'px,' + ty.toFixed(1) + 'px,0) translate(-50%,-100%) rotate(' +
        item.rot + 'deg) scale(' + scale.toFixed(3) + ')';
    }
  }

  function trySampleTerrainElevations(viewer, cfg) {
    if (!viewer || !cfg || cfg.hasRealElevation || cfg.sequenceKey === lastSampledKey) return;
    if (!viewer.terrainProvider || viewer.terrainProvider instanceof Cesium.EllipsoidTerrainProvider) return;
    if (!Array.isArray(cfg.waypoints) || cfg.waypoints.length < 2) return;
    lastSampledKey = cfg.sequenceKey;
    try {
      var cartos = cfg.waypoints.map(function (w) {
        return Cesium.Cartographic.fromDegrees(safeNum(w.lon, 0), safeNum(w.lat, 0));
      });
      var promise = Cesium.sampleTerrainMostDetailed(viewer.terrainProvider, cartos);
      if (promise && typeof promise.then === 'function') {
        promise.then(function (updated) {
          if (!routeCfg || routeCfg.sequenceKey !== cfg.sequenceKey) return;
          var elevs = [];
          for (var i = 0; i < updated.length; i++) {
            var h = Number.isFinite(updated[i].height) ? Math.max(0, updated[i].height) : 0;
            elevs.push(Math.round(h * 10) / 10);
            if (routeCfg.waypoints[i]) {
              routeCfg.waypoints[i].elevM = h;
            }
          }
          notifyBridge('onRouteElevations', { sequenceKey: cfg.sequenceKey, elevations: elevs });
        }).catch(function () {});
      }
    } catch (e) {}
  }

  function applyRouteConfig(viewer, cfg) {
    if (!viewer || typeof Cesium === 'undefined') return;
    ensureHook(viewer);
    if (!routeSource) {
      routeSource = new Cesium.CustomDataSource('capitain_route');
      viewer.dataSources.add(routeSource);
    }
    if (!cfg || !cfg.enabled || !Array.isArray(cfg.waypoints) || cfg.waypoints.length < 2) {
      clearRoute(viewer);
      return;
    }

    var isNewKey = !routeCfg || routeCfg.sequenceKey !== cfg.sequenceKey;
    routeCfg = cfg;
    applyScenarioAtmosphere(viewer, false);

    if (isNewKey) {
      routeSource.entities.removeAll();
      var fullPositions = cfg.waypoints.map(function (w) {
        var alt = cfg.hasRealElevation && safeNum(w.elevM, 0) > 8000 ? safeNum(w.elevM, 0) : 12;
        return Cesium.Cartesian3.fromDegrees(safeNum(w.lon, 0), safeNum(w.lat, 0), alt);
      });

      // Subtle full corridor guide beneath the animated orange track
      routeSource.entities.add({
        id: 'route_guide_base',
        polyline: {
          positions: fullPositions,
          width: 2.2,
          material: Cesium.Color.WHITE.withAlpha(0.28),
          clampToGround: !cfg.hasRealElevation
        }
      });

      routeTrailCoords = [fullPositions[0], fullPositions[0]];
      routeTrackerPos = fullPositions[0];

      // Progressive orange polyline (matches GPSrouteTemplate aesthetic)
      routeTrailEntity = routeSource.entities.add({
        id: 'route_live_orange',
        polyline: {
          positions: new Cesium.CallbackProperty(function () {
            return routeTrailCoords;
          }, false),
          width: 5.5,
          material: new Cesium.PolylineGlowMaterialProperty({
            glowPower: 0.22,
            taperPower: 1.0,
            color: Cesium.Color.fromCssColorString('#FF9D2E')
          }),
          clampToGround: !cfg.hasRealElevation
        }
      });

      // Crisp blue circular tracker marker with white border halo
      routeTrackerEntity = routeSource.entities.add({
        id: 'route_tracker_dot',
        position: new Cesium.CallbackProperty(function () {
          return routeTrackerPos;
        }, false),
        point: {
          pixelSize: 13,
          color: Cesium.Color.fromCssColorString('#2589FF'),
          outlineColor: Cesium.Color.WHITE,
          outlineWidth: 3.0,
          disableDepthTestDistance: Number.POSITIVE_INFINITY
        }
      });

      buildRoutePhotoDom();
      trySampleTerrainElevations(viewer, cfg);
      updateRouteGeometry(viewer, routeProgress, true);
    } else {
      updateRoutePhotos(viewer);
      requestRender(viewer);
    }
  }

  // ---------------------------------------------------------------------------
  // MODE 2: TACTICAL 3D PHYSICAL-OBJECT SCENARIO (templateObjectPhisic)
  // ---------------------------------------------------------------------------
  function clearScenario(viewer) {
    scenarioCfg = null;
    scenarioCardEls = [];
    scenarioFocusEl = null;
    if (scenarioSource && viewer) {
      try { scenarioSource.entities.removeAll(); } catch (e) {}
    }
    ensureOverlays();
    if (scenarioOverlayEl) {
      scenarioOverlayEl.classList.remove('visible');
      var cardsWrap = document.getElementById('scenarioCardsContainer');
      if (cardsWrap) cardsWrap.innerHTML = '';
    }
    if (scenarioSvgEl) {
      scenarioSvgEl.innerHTML = '';
    }
    applyScenarioAtmosphere(viewer, false);
  }

  function addModelEntity(source, opts) {
    var uri = MODEL_PATHS[opts.modelKey] || MODEL_PATHS.hazard_beacon;
    var pos = Cesium.Cartesian3.fromDegrees(opts.lon, opts.lat, opts.altM || 0);
    // Procedural .glb models use +Z forward / +Y up; after Cesium's Y-up→Z-up transform, bow is -Y.
    // Rotating clockwise by (headingDeg - 180) aligns the bow accurately to geographic compass heading.
    var hdgRad = Cesium.Math.toRadians(safeNum(opts.headingDeg, 0) - 180.0);
    var orient = Cesium.Transforms.headingPitchRollQuaternion(
      pos,
      new Cesium.HeadingPitchRoll(hdgRad, 0.0, 0.0)
    );
    var isHero = !opts.isFocal;
    return source.entities.add({
      id: opts.id,
      name: opts.name,
      position: pos,
      orientation: orient,
      model: {
        uri: uri,
        minimumPixelSize: opts.minPx || (isHero ? 92 : 62),
        maximumScale: opts.maxScale || 4200,
        scale: opts.scale || 1.0,
        runAnimations: false,
        shadows: Cesium.ShadowMode.DISABLED,
        silhouetteColor: Cesium.Color.fromCssColorString(opts.silhouetteHex || '#D7E7F2').withAlpha(0.55),
        silhouetteSize: isHero ? 0.9 : 0.75,
        color: Cesium.Color.WHITE,
        colorBlendAmount: 0.0
      }
    });
  }

  function buildScenarioDom(cfg) {
    ensureOverlays();
    scenarioCardEls = [];
    scenarioFocusEl = null;
    if (!scenarioOverlayEl) return;
    var cardsWrap = document.getElementById('scenarioCardsContainer');
    if (!cardsWrap) return;
    cardsWrap.innerHTML = '';

    if (!cfg || !cfg.enabled) {
      scenarioOverlayEl.classList.remove('visible');
      return;
    }
    scenarioOverlayEl.classList.add('visible');

    // Central focal card above the crimson triangle
    var focusDiv = document.createElement('div');
    focusDiv.className = 'scenario-focus-card';
    focusDiv.innerHTML =
      '<div class="scenario-focus-title">' + escapeHtml(cfg.focusLabel || 'OBJETIVO') + '</div>' +
      '<div class="scenario-focus-sub">' + escapeHtml(cfg.focusSublabel || '') + '</div>';
    cardsWrap.appendChild(focusDiv);
    scenarioFocusEl = { el: focusDiv, lat: cfg.focusLat, lon: cfg.focusLon, altM: 0 };

    // Actor callout cards (A / B / C / D)
    var actors = Array.isArray(cfg.actors) ? cfg.actors : [];
    for (var i = 0; i < actors.length; i++) {
      var a = actors[i];
      var card = document.createElement('div');
      card.className = 'scenario-actor-card';
      card.setAttribute('data-entity-id', String(a.entityId || ''));
      card.innerHTML =
        '<div class="scenario-actor-tab" style="background:' + escapeHtml(a.accentHex || '#C8282D') + '">' +
        escapeHtml(a.code || String(i + 1)) +
        '</div>' +
        '<div class="scenario-actor-body">' +
        '<div class="scenario-actor-title">' + escapeHtml(a.title) + '</div>' +
        '<div class="scenario-actor-sub">' + escapeHtml(a.subtitle) + '</div>' +
        '<div class="scenario-actor-meta">' + escapeHtml(a.metaLine) + '</div>' +
        '</div>';
      (function (entId) {
        card.addEventListener('click', function () {
          if (entId) notifyBridge('onEntitySelected', { id: entId });
        });
      })(a.entityId);
      cardsWrap.appendChild(card);
      scenarioCardEls.push({ el: card, actor: a });
    }
  }

  function updateScenarioCallouts(viewer) {
    if (!viewer || !scenarioCfg || !scenarioOverlayEl || !scenarioSvgEl) return;
    var w = window.innerWidth || 360;
    var h = window.innerHeight || 640;
    var topSafe = 78;
    var bottomSafe = 128;
    var svgLines = [];
    var placed = [];

    if (scenarioFocusEl) {
      var fPos = Cesium.Cartesian3.fromDegrees(safeNum(scenarioFocusEl.lon, 0), safeNum(scenarioFocusEl.lat, 0), 25);
      var fWin = projectWorld(viewer, fPos);
      if (fWin && fWin.x > 0 && fWin.x < w && fWin.y > topSafe && fWin.y < h - 40) {
        var fw = scenarioFocusEl.el.offsetWidth || 138;
        var fh = scenarioFocusEl.el.offsetHeight || 42;
        var fx = Math.max(12, Math.min(w - fw - 12, fWin.x - fw * 0.5));
        var fy = Math.max(topSafe, Math.min(h - bottomSafe - fh, fWin.y - fh - 38));
        scenarioFocusEl.el.style.opacity = '1';
        scenarioFocusEl.el.style.transform = 'translate3d(' + fx.toFixed(1) + 'px,' + fy.toFixed(1) + 'px,0)';
        placed.push({ x: fx, y: fy, w: fw, h: fh });
        svgLines.push(
          '<line x1="' + fWin.x.toFixed(1) + '" y1="' + (fWin.y - 6).toFixed(1) +
          '" x2="' + (fx + fw * 0.5).toFixed(1) + '" y2="' + (fy + fh).toFixed(1) +
          '" stroke="rgba(255,255,255,0.68)" stroke-width="1" />'
        );
      } else {
        scenarioFocusEl.el.style.opacity = '0';
      }
    }

    for (var i = 0; i < scenarioCardEls.length; i++) {
      var item = scenarioCardEls[i];
      var a = item.actor;
      var aPos = Cesium.Cartesian3.fromDegrees(safeNum(a.lon, 0), safeNum(a.lat, 0), safeNum(a.altM, 0));
      var win = projectWorld(viewer, aPos);
      if (!win || win.x < -30 || win.x > w + 30 || win.y < 10 || win.y > h - 10) {
        item.el.style.opacity = '0';
        continue;
      }

      var cw = item.el.offsetWidth || Math.min(182, w * 0.44);
      var ch = item.el.offsetHeight || 58;
      var preferRight = win.x < w * 0.52;
      var cx = preferRight ? (win.x + 24) : (win.x - 24 - cw);
      var cy = win.y - ch - 26;
      if (cy < topSafe) cy = win.y + 18;
      cx = Math.max(10, Math.min(w - cw - 10, cx));
      cy = Math.max(topSafe, Math.min(h - bottomSafe - ch, cy));

      // Simple vertical anti-collision separation against placed cards
      for (var tries = 0; tries < 5; tries++) {
        var hit = false;
        for (var p = 0; p < placed.length; p++) {
          var r = placed[p];
          var overlap = !(cx + cw + 6 < r.x || r.x + r.w + 6 < cx || cy + ch + 6 < r.y || r.y + r.h + 6 < cy);
          if (overlap) {
            hit = true;
            if (cy + ch * 0.5 >= r.y + r.h * 0.5) cy = r.y + r.h + 8;
            else cy = r.y - ch - 8;
            cy = Math.max(topSafe, Math.min(h - bottomSafe - ch, cy));
          }
        }
        if (!hit) break;
      }
      placed.push({ x: cx, y: cy, w: cw, h: ch });

      item.el.style.opacity = '1';
      item.el.style.transform = 'translate3d(' + cx.toFixed(1) + 'px,' + cy.toFixed(1) + 'px,0)';

      var ax = (cx + cw * 0.5 >= win.x) ? cx : (cx + cw);
      var ay = cy + 12;
      var col = a.accentHex || '#D93636';
      svgLines.push(
        '<circle cx="' + win.x.toFixed(1) + '" cy="' + win.y.toFixed(1) + '" r="3.2" fill="' + col + '" stroke="#ffffff" stroke-width="0.9" />' +
        '<line x1="' + win.x.toFixed(1) + '" y1="' + win.y.toFixed(1) +
        '" x2="' + ax.toFixed(1) + '" y2="' + ay.toFixed(1) +
        '" stroke="rgba(241,245,249,0.78)" stroke-width="1.1" />'
      );
    }

    scenarioSvgEl.setAttribute('viewBox', '0 0 ' + w + ' ' + h);
    scenarioSvgEl.innerHTML = svgLines.join('');
  }

  function applyScenarioConfig(viewer, cfg) {
    if (!viewer || typeof Cesium === 'undefined') return;
    ensureHook(viewer);
    if (!scenarioSource) {
      scenarioSource = new Cesium.CustomDataSource('capitain_scenario');
      viewer.dataSources.add(scenarioSource);
    }
    if (!cfg || !cfg.enabled) {
      clearScenario(viewer);
      return;
    }

    var isNewKey = !scenarioCfg || scenarioCfg.sequenceKey !== cfg.sequenceKey;
    scenarioCfg = cfg;
    applyScenarioAtmosphere(viewer, true);

    if (isNewKey) {
      scenarioSource.entities.removeAll();
      var fLat = safeNum(cfg.focusLat, 0);
      var fLon = safeNum(cfg.focusLon, 0);
      var spanM = Math.max(900, Math.min(900000, safeNum(cfg.rangeMeters, 15000) * 0.28));

      // 1. Geodetic tactical coordinate grid draped around the focal incident
      var gridLines = 6;
      var halfGrid = spanM * 1.45;
      var step = (halfGrid * 2) / gridLines;
      var gridCol = Cesium.Color.fromCssColorString('#94A3B8').withAlpha(0.24);
      for (var gx = 0; gx <= gridLines; gx++) {
        var east = -halfGrid + gx * step;
        var pA = offsetLatLon(fLat, fLon, east, -halfGrid);
        var pB = offsetLatLon(fLat, fLon, east, halfGrid);
        scenarioSource.entities.add({
          polyline: {
            positions: Cesium.Cartesian3.fromDegreesArray([pA.lon, pA.lat, pB.lon, pB.lat]),
            width: 0.9,
            material: gridCol,
            clampToGround: true
          }
        });
      }
      for (var gy = 0; gy <= gridLines; gy++) {
        var north = -halfGrid + gy * step;
        var pC = offsetLatLon(fLat, fLon, -halfGrid, north);
        var pD = offsetLatLon(fLat, fLon, halfGrid, north);
        scenarioSource.entities.add({
          polyline: {
            positions: Cesium.Cartesian3.fromDegreesArray([pC.lon, pC.lat, pD.lon, pD.lat]),
            width: 0.9,
            material: gridCol,
            clampToGround: true
          }
        });
      }

      // 2. Crimson translucent focal triangle zone with crisp white border
      var triR = spanM * 0.34;
      var t0 = offsetLatLon(fLat, fLon, 0, triR * 1.15);
      var t1 = offsetLatLon(fLat, fLon, -triR * 1.08, -triR * 0.72);
      var t2 = offsetLatLon(fLat, fLon, triR * 1.08, -triR * 0.72);
      var triRing = [t0.lon, t0.lat, t1.lon, t1.lat, t2.lon, t2.lat];
      scenarioSource.entities.add({
        id: 'scenario_focal_triangle',
        polygon: {
          hierarchy: Cesium.Cartesian3.fromDegreesArray(triRing),
          material: Cesium.Color.fromCssColorString('#B91C1C').withAlpha(0.42),
          outline: false,
          classificationType: Cesium.ClassificationType.BOTH
        }
      });
      scenarioSource.entities.add({
        polyline: {
          positions: Cesium.Cartesian3.fromDegreesArray([t0.lon, t0.lat, t1.lon, t1.lat, t2.lon, t2.lat, t0.lon, t0.lat]),
          width: 2.0,
          material: Cesium.Color.WHITE.withAlpha(0.92),
          clampToGround: true
        }
      });

      // 3. Central focal 3D .glb model
      addModelEntity(scenarioSource, {
        id: 'scenario_focal_model',
        name: cfg.focusLabel || 'Objetivo',
        modelKey: cfg.focusModelKey || 'hazard_beacon',
        lat: fLat,
        lon: fLon,
        altM: 0,
        headingDeg: 45,
        isFocal: true,
        minPx: 54,
        silhouetteHex: '#FFFFFF'
      });

      // 4. Concentric polar radar range rings under each actor + vector arrows to focal point + .glb actors
      var actors = Array.isArray(cfg.actors) ? cfg.actors : [];
      for (var i = 0; i < actors.length; i++) {
        var a = actors[i];
        var aLat = safeNum(a.lat, fLat);
        var aLon = safeNum(a.lon, fLon);
        var aAlt = safeNum(a.altM, 0);
        var ringBase = Math.max(spanM * 0.16, 400);
        for (var rk = 1; rk <= 3; rk++) {
          var ringFlat = buildCircleRing(aLat, aLon, ringBase * rk * 0.55, 40);
          scenarioSource.entities.add({
            polyline: {
              positions: Cesium.Cartesian3.fromDegreesArray(ringFlat),
              width: rk === 1 ? 1.4 : 0.85,
              material: Cesium.Color.fromCssColorString('#0F172A').withAlpha(rk === 1 ? 0.58 : 0.34),
              clampToGround: true
            }
          });
        }
        // Subtle glowing cyan outer ring for clear tactical grouping
        scenarioSource.entities.add({
          polyline: {
            positions: Cesium.Cartesian3.fromDegreesArray(buildCircleRing(aLat, aLon, ringBase * 1.15, 44)),
            width: 1.0,
            material: Cesium.Color.fromCssColorString(a.accentHex || '#5CE1FF').withAlpha(0.32),
            clampToGround: true
          }
        });

        // Vector arrow connecting actor directly to the central focal incident
        scenarioSource.entities.add({
          polyline: {
            positions: Cesium.Cartesian3.fromDegreesArrayHeights([aLon, aLat, Math.max(12, aAlt), fLon, fLat, 16]),
            width: 1.8,
            material: new Cesium.PolylineArrowMaterialProperty(Cesium.Color.WHITE.withAlpha(0.86))
          }
        });

        addModelEntity(scenarioSource, {
          id: String(a.entityId || ('scenario_actor_' + i)),
          name: a.title || ('Actor ' + a.code),
          modelKey: a.modelKey || 'vessel_ship',
          lat: aLat,
          lon: aLon,
          altM: aAlt,
          headingDeg: safeNum(a.headingDeg, 0),
          isFocal: false,
          minPx: 88,
          silhouetteHex: a.accentHex || '#E2E8F0'
        });
      }

      // Outer focal sweep ring
      scenarioSource.entities.add({
        polyline: {
          positions: Cesium.Cartesian3.fromDegreesArray(buildCircleRing(fLat, fLon, spanM * 0.96, 64)),
          width: 1.1,
          material: Cesium.Color.fromCssColorString('#E2E8F0').withAlpha(0.34),
          clampToGround: true
        }
      });

      buildScenarioDom(cfg);

      // Dramatic 3/4 oblique tactical establishing camera shot
      var center = Cesium.Cartesian3.fromDegrees(fLon, fLat, 0);
      viewer.camera.flyToBoundingSphere(new Cesium.BoundingSphere(center, 0), {
        offset: new Cesium.HeadingPitchRange(
          Cesium.Math.toRadians(safeNum(cfg.compassCenterDeg, 18) - 18),
          Cesium.Math.toRadians(-34),
          Math.max(2400, Math.min(3800000, safeNum(cfg.rangeMeters, 28000)))
        ),
        duration: 1.85,
        easingFunction: Cesium.EasingFunction.CUBIC_IN_OUT
      });
    }

    updateScenarioCallouts(viewer);
    requestRender(viewer);
  }

  function ensureHook(viewer) {
    if (!viewer || hookedViewer === viewer) return;
    hookedViewer = viewer;
    viewer.scene.postRender.addEventListener(function () {
      var now = performance.now();
      if (now - lastProjectionMs < 24) return;
      lastProjectionMs = now;
      if (routeCfg && routeCfg.enabled) updateRoutePhotos(viewer);
      if (scenarioCfg && scenarioCfg.enabled) updateScenarioCallouts(viewer);
    });
  }

  window.CapitainSpatialModes = {
    setRouteFlythrough: function (viewer, cfg) {
      clearScenario(viewer);
      applyRouteConfig(viewer, cfg);
    },
    setRouteProgress: function (viewer, progress, followCam) {
      routeProgress = clamp01(progress);
      if (typeof followCam === 'boolean') routeFollowCam = followCam;
      updateRouteGeometry(viewer, routeProgress, false);
    },
    setTacticalScenario: function (viewer, cfg) {
      clearRoute(viewer);
      applyScenarioConfig(viewer, cfg);
    },
    clearAll: function (viewer) {
      clearRoute(viewer);
      clearScenario(viewer);
    },
    modelUriFor: function (key) {
      return MODEL_PATHS[key] || MODEL_PATHS.hazard_beacon;
    }
  };
})();
