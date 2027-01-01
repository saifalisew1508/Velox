const assert = require('node:assert/strict');
const { playerData, catalog } = require('../app/src/main/assets/media-bridge/formats.js');
const id = 'example_123';
const link = n => 'https://r.test.googlevideo.com/videoplayback?itag=' + n;
const item = (n, type = 'video/mp4') => ({ url: link(n), mimeType: type, height: 720, bitrate: 256000 });
const data = {
  videoDetails: { videoId: id, title: 'this } is " { a test' },
  playabilityStatus: { status: 'OK' },
  streamingData: {
    formats: [item(1), item(1)],
    adaptiveFormats: [item(2), item(3,'video/webm'), item(4,'audio/webm'), item(5,'audio/mp4'),
      {...item(6), signatureCipher:'secret'}, {...item(7), drmFamilies:['restricted']},
      {...item(8), url:link(8)+'&range=1-5'}, {...item(9), url:'https://googlevideo.com.invalid/fake'},
      {...item(10), url:'https://evil@r.googlevideo.com/file'}],
    hlsManifestUrl: link(11), dashManifestUrl: link(12)
  }
};
assert.deepEqual(playerData('var ytInitialPlayerResponse = '+JSON.stringify(data)+'; more();'), data);
assert.deepEqual(playerData("window['ytInitialPlayerResponse']="+JSON.stringify(data)),data);
assert.equal(playerData('var ytInitialPlayerResponse = {bad'),null);
assert.deepEqual(playerData('window.ytInitialPlayerResponse='+JSON.stringify(data)),data);
assert.deepEqual(playerData(JSON.stringify({player_response:JSON.stringify(data)})),data);
assert.deepEqual(playerData(JSON.stringify(data)),data);
assert.equal(playerData('{"player_response":"invalid"}'),null);
assert.equal(catalog(data,'wrong').length,0);
assert.deepEqual(catalog(data,id).map(f=>f.url), [1,2,3,4,5,11,12].map(link));
assert.equal(catalog({...data,playabilityStatus:{status:'LOGIN_REQUIRED'}},id).length,0);
assert.equal(catalog({...data,videoDetails:{videoId:id,isLiveContent:true}},id).length,0);
assert.equal(catalog({...data,streamingData:{formats:[{...item(1),url:link(1)+'&Range=1-2'}]}},id).length,0);
assert.equal(catalog({...data,streamingData:{formats:Array.from({length:120},(_,i)=>item(i))}},id).length,96);
data.streamingData.drmFamilies = ['test'];
assert.equal(catalog(data,id).length,0);
console.log('Format extraction, duplicate qualities, restrictions, origin and partial URL checks passed');
const {unavailable} = require('../app/src/main/assets/media-bridge/formats.js');
assert.equal(unavailable(data),'protected');
delete data.streamingData.drmFamilies;
const quoted = JSON.stringify(JSON.stringify(data));
assert.deepEqual(playerData('var ytInitialPlayerResponse = JSON.parse('+quoted+');'),data);
assert.deepEqual(playerData("ytInitialPlayerResponse = '"+JSON.stringify(data).replaceAll('\\','\\\\').replaceAll('{','\\x7b')+"';"),data);
assert.equal(playerData("ytInitialPlayerResponse = JSON.parse(getPlayer())"),null);
assert.equal(unavailable({playabilityStatus:{status:'LOGIN_REQUIRED'}}),'login');
assert.equal(unavailable({streamingData:{formats:[{cipher:'x'}]}}),'restricted');
data.videoDetails.lengthSeconds='60';
assert.equal(catalog(data,id)[0].estimate,1920000);
console.log("Quoted player metadata, unavailable formats and size estimates passed");
