function firstPresent(...values) {
  return values.find((value) => value !== undefined && value !== null && value !== '') ?? null;
}

export function normalizeTrack(track) {
  const user = track.user || {};
  return {
    id: String(firstPresent(track.id, track.urn, '')),
    urn: String(firstPresent(track.urn, track.id, '')),
    title: firstPresent(track.title, 'SoundCloud Track'),
    artist: firstPresent(user.username, track.user?.permalink, track.publisher_metadata?.artist, 'Unknown Artist'),
    duration: Number(firstPresent(track.duration, 0)),
    durationSeconds: Math.round(Number(firstPresent(track.duration, 0)) / 1000),
    permalinkUrl: firstPresent(track.permalink_url, track.uri),
    artworkUrl: firstPresent(track.artwork_url, user.avatar_url),
    downloadable: Boolean(track.downloadable),
    access: firstPresent(track.access, track.policy),
    streamable: track.streamable !== false,
    genre: firstPresent(track.genre),
    description: firstPresent(track.description),
  };
}

export function normalizePlaylist(playlist) {
  return {
    id: String(firstPresent(playlist.id, playlist.urn, '')),
    urn: String(firstPresent(playlist.urn, playlist.id, '')),
    title: firstPresent(playlist.title, 'SoundCloud playlist'),
    permalinkUrl: firstPresent(playlist.permalink_url, playlist.uri),
    artworkUrl: firstPresent(playlist.artwork_url, playlist.user?.avatar_url),
    trackCount: Number(firstPresent(playlist.track_count, playlist.tracks?.length, 0)),
    tracks: Array.isArray(playlist.tracks) ? playlist.tracks.map(normalizeTrack) : [],
  };
}

export function normalizeTrackCollection(json) {
  const collection = Array.isArray(json.collection) ? json.collection : Array.isArray(json) ? json : [];
  return collection.map((item) => normalizeTrack(item.track || item));
}
