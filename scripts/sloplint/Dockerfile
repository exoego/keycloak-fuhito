# The image that scripts/sloplint.sh runs. It holds sloplint and nothing else.
# The build has the network and no project file. The check runs from this image with no network.

FROM debian:trixie-slim@sha256:8aa5a7bf5a1955bddbe7d74fcdd0b91ab30e74362a8b73af672b0481b35b44a0 AS download
# renovate: datasource=github-releases depName=gosuda/sloplint
ARG SLOPLINT_VERSION=v0.2.0
ARG RELEASE=https://github.com/gosuda/sloplint/releases/download/${SLOPLINT_VERSION}/sloplint-${SLOPLINT_VERSION}
# A new version needs the two checksums of its release. Take them from the ".sha256" files of the release,
# after "gh attestation verify <archive> --repo gosuda/sloplint" passes for each archive.
ADD --checksum=sha256:614d74015d603adc4b34335f61d3d408c5e515f54d5a9a2cd3112d1ee82dfd85 \
    ${RELEASE}-x86_64-unknown-linux-gnu.tar.gz /download/x86_64.tar.gz
ADD --checksum=sha256:7e53777a3177cdd92cb3da9660a26f463f369f51f23bb80f8f3eec762580c846 \
    ${RELEASE}-aarch64-unknown-linux-gnu.tar.gz /download/aarch64.tar.gz
RUN mkdir /opt/sloplint && tar -xzf "/download/$(uname -m).tar.gz" -C /opt/sloplint sloplint

FROM debian:trixie-slim@sha256:8aa5a7bf5a1955bddbe7d74fcdd0b91ab30e74362a8b73af672b0481b35b44a0
COPY --from=download /opt/sloplint/sloplint /usr/local/bin/sloplint
USER nobody
ENTRYPOINT ["sloplint"]
