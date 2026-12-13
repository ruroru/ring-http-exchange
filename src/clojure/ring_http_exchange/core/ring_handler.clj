(ns ^:no-doc ring-http-exchange.core.ring-handler
  (:require [clojure.tools.logging :as logger])
  (:import (java.util.concurrent CompletableFuture Executor)))


(def ^:private ^:const error-response {:status  500
                                       :body    "Internal Server Error"
                                       :headers {"Content-type" "text/html"}})

(defn get-exchange-response [handler request-map]
  (try (handler request-map)
       (catch Throwable t
         (logger/error (.getMessage ^Throwable t))
         error-response)))

(deftype AsyncResolve [^CompletableFuture cf]
  clojure.lang.IFn
  (invoke [_ res] (.complete cf res)))

(deftype AsyncReject [^CompletableFuture cf]
  clojure.lang.IFn
  (invoke [_ _] (.complete cf :error)))

(deftype AsyncWork [handler request-map ^CompletableFuture cf]
  Runnable
  (run [_]
    (try
      (handler request-map
               (AsyncResolve. cf)
               (AsyncReject. cf))
      (catch Throwable _
        (.complete cf :error)))))

(defn get-async-exchange-response
  [handler executor request-map exchange response-fn]
  (let [cf   (CompletableFuture.)
        work (AsyncWork. handler request-map cf)]
    (if executor
      (.execute ^Executor executor work)
      (.run work))
    (let [result (.get cf)]
      (if (= result :error)
        (response-fn exchange error-response)
        (response-fn exchange result)))))

(defn get-future-exchange-response [handler request-map exchange response-fn]
  (try
    (let [^CompletableFuture cf (handler request-map)
          result (.get cf)]
      (if result
        (response-fn exchange result)
        (response-fn exchange error-response)))
    (catch Throwable t
      (logger/error (.getMessage ^Throwable t))
      (response-fn exchange error-response))))
