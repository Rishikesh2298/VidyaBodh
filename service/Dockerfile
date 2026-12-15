FROM node:22-alpine
WORKDIR /app
COPY server.mjs learning.mjs provider.mjs .
USER node
ENV PORT=8080
EXPOSE 8080
CMD ["node", "server.mjs"]
