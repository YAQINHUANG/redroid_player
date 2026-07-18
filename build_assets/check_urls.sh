#!/bin/bash
for u in \
  'https://test-videos.co.uk/vids/bigbuckbunny/mp4/h265/2160/Big_Buck_Bunny_2160_10s_1MB.mp4' \
  'https://test-videos.co.uk/vids/bigbuckbunny/mp4/h265/2160/Big_Buck_Bunny_2160_10s_2MB.mp4' \
  'https://test-videos.co.uk/vids/bigbuckbunny/mp4/h265/2160/Big_Buck_Bunny_2160_20s_2MB.mp4' \
  'https://test-videos.co.uk/vids/bigbuckbunny/mp4/h265/2160/Big_Buck_Bunny_2160_30s_2MB.mp4' \
  'https://test-videos.co.uk/vids/bigbuckbunny/mp4/h265/1080/Big_Buck_Bunny_1080_10s_1MB.mp4' ; do
  code=$(curl -s -o /dev/null -w '%{http_code}' -L "$u")
  echo "$code  $u"
done
