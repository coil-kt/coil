WITH threads AS (SELECT t.utid, CASE WHEN t.is_main_thread=1 THEN 'UI' ELSE 'RT' END role FROM thread t join process p using(upid) WHERE p.name like 'coil3.scrollbench.%' and (t.is_main_thread=1 or t.name='RenderThread')),
 raw AS (SELECT role, s.name, s.ts,s.dur FROM slice s JOIN thread_track tt ON tt.id=s.track_id JOIN threads USING(utid)
 WHERE s.dur>0 AND (s.name GLOB 'Choreographer#doFrame [0-9]*' OR s.name GLOB 'DrawFrames [0-9]*' OR s.name GLOB 'alpha caused saveLayer*' OR s.name GLOB 'Drawing *' OR s.name IN ('Record View#draw()', 'AndroidOwner:draw','Recomposer:recompose','Compose:applyChanges','postAndWait','syncFrameState','prepareTree','eglSwapBuffersWithDamageKHR','flush commands','TextureOp','animation','Compose:recompose','Recomposer:animation')))
 SELECT 'M' as role,name,ts,dur FROM slice WHERE name GLOB 'measured-*'
 UNION ALL SELECT role,name,ts,dur FROM raw
 UNION ALL SELECT role,'sched-'||s.state,ts,dur FROM thread_state s JOIN threads USING(utid) WHERE dur>0 ORDER BY ts;
