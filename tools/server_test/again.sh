#!/bin/bash
# again.sh <server folder> <times> <port>: plays some scenes over and over, to catch what only fails now and then.
cd "$(dirname "$0")/../.." || exit 1
sed -i "s/^server-port=.*/server-port=$3/;s/^server-portv6=.*/server-portv6=$(($3 + 1))/" "$1/server.properties"
for i in $(seq "$2"); do
    python3 tools/server_test/run.py "$1" ${FIRST:-600} > "$1/run$i.txt" 2>&1 && echo "$i good" >> "$1/again.txt" || echo "$i BAD" >> "$1/again.txt"
done
