package cn.xiaozhou233.juiceaddons.network;

import java.io.IOException;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import okhttp3.*;

public final class HttpClient {

  private static final MediaType JSON = MediaType.parse("application/json; charset=utf-8");

  // OkHttp's default dispatcher uses non-daemon threads, which can keep the
  // game process alive during shutdown and trigger the client shutdown watchdog.
  private static final ThreadFactory THREAD_FACTORY =
      new ThreadFactory() {
        private final AtomicInteger counter = new AtomicInteger();

        @Override
        public Thread newThread(Runnable runnable) {
          Thread thread =
              new Thread(runnable, "JuiceAddons HTTP " + counter.incrementAndGet());
          thread.setDaemon(true);
          return thread;
        }
      };

  private static final OkHttpClient CLIENT =
      new OkHttpClient.Builder()
          .dispatcher(new Dispatcher(Executors.newCachedThreadPool(THREAD_FACTORY)))
          .connectTimeout(20, TimeUnit.SECONDS)
          .readTimeout(30, TimeUnit.SECONDS)
          .writeTimeout(30, TimeUnit.SECONDS)
          .callTimeout(60, TimeUnit.SECONDS)
          .retryOnConnectionFailure(true)
          .build();

  private HttpClient() {}

  public static OkHttpClient getClient() {
    return CLIENT;
  }

  // Releases network threads while the game is shutting down.
  public static void shutdown() {
    CLIENT.dispatcher().cancelAll();
    CLIENT.connectionPool().evictAll();
    CLIENT.dispatcher().executorService().shutdownNow();
  }

  // GET request
  public static Response get(String url) throws IOException {
    Request request = new Request.Builder().url(url).get().build();

    return CLIENT.newCall(request).execute();
  }

  // POST JSON request
  public static Response post(String url, String json) throws IOException {
    RequestBody body = RequestBody.create(JSON, json);

    Request request = new Request.Builder().url(url).post(body).build();

    return CLIENT.newCall(request).execute();
  }

  // Asynchronous GET request
  public static void getAsync(String url, Callback callback) {
    Request request = new Request.Builder().url(url).get().build();

    CLIENT.newCall(request).enqueue(callback);
  }

  // Asynchronous POST JSON request
  public static void postAsync(String url, String json, Callback callback) {
    RequestBody body = RequestBody.create(JSON, json);

    Request request = new Request.Builder().url(url).post(body).build();

    CLIENT.newCall(request).enqueue(callback);
  }
}
